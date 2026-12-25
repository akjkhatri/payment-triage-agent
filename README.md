# payment-triage-agent

An AI agent that explains why a card payment failed and proposes a next step. It will never move money on its own: any reversal will need a person to approve it.

> **Status: in development.** The agent can explain a failed payment and find similar failures. It is read-only for now.
>
> **Known limitations:** the model can still word an answer badly, so check it before you act. On a computer without a strong GPU, one answer can take a few minutes.

All transactions, banks and merchants in this repository are made up.

## Roadmap

- [x] Database and demo transactions
- [x] Read-only agent with one tool
- [x] Explain ISO 8583 response codes from a fixed list, not from the model's memory
- [x] Mask card numbers in questions and merchant notes
- [x] Find similar failures
- [ ] Reversal with human approval and an audit trail
- [ ] More guardrails and prompt injection tests
- [ ] Evals with published results

## Built with

Java 21, Spring Boot 4.2, Spring AI 2.1, Ollama, PostgreSQL, Flyway and Testcontainers.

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

All three are read-only. The model never touches the database itself, and it can make at most 10 tool calls per question.

## Run it

You need JDK 21, Docker, and [Ollama](https://ollama.com) with a model that supports tools:

```shell
ollama pull qwen3:8b
./mvnw spring-boot:run
```

This starts Postgres from `compose.yaml` and loads the demo transactions, `TX-1001` to `TX-1010`. On Windows, use `mvnw.cmd` instead of `./mvnw`. Then ask a question:

```shell
curl http://127.0.0.1:8080/api/triage -H "Content-Type: application/json" -d '{"question": "Why did TX-1001 fail?"}'
```

In PowerShell:

```powershell
Invoke-RestMethod http://127.0.0.1:8080/api/triage -Method Post -ContentType application/json -Body '{"question": "Why did TX-1001 fail?"}'
```

Other questions to try:

- `Did other payments fail the same way as TX-1004?`
- `What does response code 91 mean?`

Settings, as environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `OLLAMA_MODEL` | `qwen3:8b` | Model to use |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama server |
| `OLLAMA_TIMEOUT` | `5m` | Time limit for one model call |

If you get a 503 error, check that Ollama is running and that you have downloaded the model.

## Test it

| Command | Runs | Needs |
|---|---|---|
| `./mvnw test` | Unit tests | Nothing |
| `./mvnw verify` | Unit, integration and end-to-end tests, with a fake model | Docker |
| `./mvnw verify "-Dlive=true"` | All of the above, plus two tests with the real model | Docker and Ollama |

## Data protection

Only masked card numbers (first six and last four digits) are stored. Both the Java model and the database reject a full card number.

Card numbers typed into a question or a merchant note are masked before the model sees them. This covers the usual formats, not every possible one.

The API has no login yet, so it accepts requests only from your own computer.

## License

[Apache License 2.0](LICENSE)
