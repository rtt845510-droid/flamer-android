"""Groq implementation of the FLAMER model runtime contract."""

from app.core.runtime import output_token_limit


class GroqRuntime:
    def build_payload(self, model: str, messages: list[dict], reasoning_effort: str) -> dict:
        return {
            "model": model,
            "messages": messages,
            "stream": False,
            "max_completion_tokens": output_token_limit(reasoning_effort),
            "reasoning_effort": reasoning_effort,
        }

    def extract_reply(self, response_data: dict) -> str:
        try:
            reply = response_data["choices"][0]["message"]["content"]
        except (KeyError, IndexError, TypeError) as exc:
            raise ValueError("Provider returned an unexpected response shape") from exc

        if isinstance(reply, list):
            reply = "\\n".join(
                str(part.get("text", ""))
                for part in reply
                if isinstance(part, dict)
            )
        if not isinstance(reply, str) or not reply.strip():
            raise ValueError("Provider returned an empty response")
        return reply.strip()
