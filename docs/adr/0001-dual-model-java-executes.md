# Dual AI Recommends, Java Validates and Executes

We split understanding (`gemini-decision-2` for calibrated probabilities with zero output tokens, `gemini-3.5-flash-lite` for multilingual replies) from execution: deterministic Java owns every safety gate, policy check, and TMS write. We deliberately excluded `pgvector` for customer chats because NDR resolution is a policy/state-machine problem and vectorizing chat transcripts creates unnecessary PII leakage risk.
