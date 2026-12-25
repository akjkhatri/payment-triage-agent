# payment-triage-agent

An AI agent that explains why a card payment failed and proposes a next step. It can ask for a reversal, but only a person can approve one.

> **Status: in development.** The agent can explain a failed payment, find similar failures and ask for a reversal. Reversals only update the demo database; nothing is sent to a card network.
>
> **Known limitations:** the model can still word an answer badly, so check it before you act. On a computer without a strong GPU, one answer can take a few minutes.

All transactions, banks and merchants in this repository are made up.

## Roadmap

- [x] Database and demo transactions
- [x] Read-only agent with one tool
- [x] Explain ISO 8583 response codes from a fixed list, not from the model's memory
- [x] Mask card numbers in questions and merchant notes
- [x] Find similar failures
- [x] Reversal with human approval and an audit trail
- [ ] More guardrails and prompt injection tests
- [ ] Evals with published results

## Built with

Java 21, Spring Boot 4.2, Spring Security, Spring AI 2.1, Ollama, PostgreSQL, Flyway and Testcontainers.

## How it works

1. You send a question to `POST /api/triage`.
2. The model asks for one of the tools below.
3. Spring AI runs the tool and sends the result back. For a payment, that includes what its response code means.
4. The model writes the answer from that result.

| Tool | What it does |
|---|---|
| `getTransaction` | Looks up one payment and explains its response code |
| `findSimilarFailures` | Finds failures with the same code within 24 hours before or after a payment, and counts how many share its issuer |
| `explainResponseCode` | Explains a response code on its own |
| `requestReversal` | Creates a request that waits for a person. It does not change the payment |

The first three are read-only, and no tool can approve a request. The model never touches the database itself, and it can make at most 10 tool calls per question.

## Reversals need a person

1. An operator asks for a reversal, and the model calls `requestReversal`.
2. `ReversalPolicy` checks the rules in Java, not in the prompt:
   - Only a timed-out payment can be reversed.
   - The limit is 1,000 GBP or USD. Other currencies are refused.
3. The request waits for up to 24 hours.
4. An approver sees the payment details from the database and approves or rejects the request. Nobody can approve their own.
5. The rules are checked again, and only then is the payment marked `REVERSED`.

The reason on a request is written by the AI, so approvers should decide from the payment details. The `reversalRequests` field in an answer comes from the database, so trust it over the model's text.

Every request, refusal and decision is stored in `audit_event`. A trigger blocks changes and deletes, but a database owner can still bypass it. A real system should also give the app a database user with fewer rights.

You can change the limits and the waiting time under `triage.reversal` in `application.yaml`.

## Run it

You need JDK 21, Docker, and [Ollama](https://ollama.com) with a model that supports tools:

```shell
ollama pull qwen3:8b
./mvnw spring-boot:run
```

This starts Postgres from `compose.yaml` and loads the demo transactions, `TX-1001` to `TX-1010`. On Windows, use `mvnw.cmd` instead of `./mvnw`. Then ask a question:

```shell
curl http://127.0.0.1:8080/api/triage -u operator:operator -H "Content-Type: application/json" -d '{"question": "Why did TX-1001 fail?"}'
```

Other questions to try:

- `Did other payments fail the same way as TX-1004?`
- `What does response code 91 mean?`
- `TX-1003 timed out. Please reverse it.`

After the last one, see what is waiting and approve it with the request's `id`:

```shell
curl http://127.0.0.1:8080/api/reversals -u approver:approver
curl http://127.0.0.1:8080/api/reversals/REQUEST_ID/decision -u approver:approver -H "Content-Type: application/json" -d '{"decision": "APPROVE"}'
```

Use `REJECT` to turn it down.

In PowerShell:

```powershell
function Login($name, $password) {
    @{ Authorization = "Basic " + [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("${name}:$password")) }
}
$api = "http://127.0.0.1:8080/api"

$answer = Invoke-RestMethod "$api/triage" -Method Post -Headers (Login operator operator) -ContentType application/json -Body '{"question": "TX-1003 timed out. Please reverse it."}'
$answer.answer

$id = $answer.reversalRequests[0].id
Invoke-RestMethod "$api/reversals/$id/decision" -Method Post -Headers (Login approver approver) -ContentType application/json -Body '{"decision": "APPROVE"}'
```

Settings, as environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `OLLAMA_MODEL` | `qwen3:8b` | Model to use |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama server |
| `OLLAMA_TIMEOUT` | `5m` | Time limit for one model call |
| `OPERATOR_PASSWORD` | `operator` | Password of the demo user `operator` |
| `APPROVER_PASSWORD` | `approver` | Password of the demo user `approver` |

If you get a 503 error, check that Ollama is running and that you have downloaded the model.

## Test it

| Command | Runs | Needs |
|---|---|---|
| `./mvnw test` | Unit tests | Nothing |
| `./mvnw verify` | Unit, integration and end-to-end tests, with a fake model | Docker |
| `./mvnw verify "-Dlive=true"` | All of the above, plus three tests with the real model | Docker and Ollama |

## Data protection

Only masked card numbers (first six and last four digits) are stored. Both the Java model and the database reject a full card number.

Card numbers typed into a question or a merchant note are masked before the model sees them. This covers the usual formats, not every possible one.

The demo logins above are public, so the API accepts requests only from your own computer. A real system should use its own identity provider and HTTPS.

## License

[Apache License 2.0](LICENSE)
