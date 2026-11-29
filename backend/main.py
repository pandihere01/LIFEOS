import httpx

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel

app = FastAPI(
    title="LIFEOS AI Engine",
    description="Local AI backend powered by Ollama",
    version="1.0.0"
)

OLLAMA_URL = "http://127.0.0.1:11434/api/chat"
MODEL_NAME = "qwen3.5:4b"


class ChatRequest(BaseModel):
    message: str


@app.get("/")
async def root():
    return {
        "app": "LIFEOS",
        "message": "LIFEOS AI Engine is running",
        "status": "online"
    }


@app.get("/health")
async def health():
    return {
        "status": "healthy",
        "service": "LIFEOS AI Engine"
    }


@app.post("/chat")
async def chat(request: ChatRequest):

    if not request.message.strip():
        raise HTTPException(
            status_code=400,
            detail="Message cannot be empty"
        )

    payload = {
        "model": MODEL_NAME,
        "messages": [
            {
                "role": "system",
                "content": (
                    "You are LIFEOS, a helpful personal AI assistant. "
                    "Give clear, concise and useful answers. "
                    "Do not reveal internal reasoning or thinking processes. "
                    "Return only the final answer."
                )
            },
            {
                "role": "user",
                "content": request.message
            }
        ],
        "stream": False
    }

    try:
        async with httpx.AsyncClient(timeout=180.0) as client:
            response = await client.post(
                OLLAMA_URL,
                json=payload
            )

            response.raise_for_status()
            result = response.json()

            return {
                "app": "LIFEOS",
                "model": MODEL_NAME,
                "response": result["message"]["content"]
            }

    except httpx.TimeoutException:
        raise HTTPException(
            status_code=504,
            detail="AI model took too long to respond"
        )

    except httpx.HTTPError as error:
        raise HTTPException(
            status_code=502,
            detail=f"Ollama communication failed: {str(error)}"
        )
