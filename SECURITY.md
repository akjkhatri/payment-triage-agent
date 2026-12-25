# Security

This is a demo project. It uses made-up data and sends nothing to a card network. Do not use it with real payments or real card data.

## Report a problem

Please report security problems privately: open the **Security** tab of this repository and choose **Report a vulnerability**. Do not open a public issue.

Useful reports include ways to:

- create or approve a reversal without the right person asking for it
- get a full card number to the model, the database or the logs
- change or avoid the audit records

A model that gives a wrong or odd answer is not a security problem by itself. Please open a normal issue for that.

## Known limits

The [README](README.md) lists the guardrails and what they do not cover. In particular, the demo logins are public, so the app accepts requests only from the computer it runs on.
