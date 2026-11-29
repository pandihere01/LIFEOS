
import json
import re
import httpx

from datetime import datetime, date
from zoneinfo import ZoneInfo

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel


app = FastAPI(
    title="LIFEOS AI Engine",
    description="Local AI backend powered by Ollama",
    version="1.4.0"
)

OLLAMA_URL = "http://127.0.0.1:11434/api/chat"
MODEL_NAME = "qwen3.5:4b"
TIMEZONE = ZoneInfo("Asia/Kolkata")

WEEKDAYS = {
    "MONDAY": 1,
    "TUESDAY": 2,
    "WEDNESDAY": 3,
    "THURSDAY": 4,
    "FRIDAY": 5,
    "SATURDAY": 6,
    "SUNDAY": 7
}

ALLOWED_INTENTS = {
    "create_task",
    "list_tasks",
    "complete_task",
    "delete_task",
    "create_reminder",
    "list_reminders",
    "create_event",
    "list_events",
    "create_habit",
    "general_question",
    "unknown"
}

ALLOWED_TASK_TYPES = {
    "one_time",
    "weekly"
}

ALLOWED_HABIT_FREQUENCIES = {
    "DAILY",
    "SELECTED_DAYS",
    "WEEKLY_TARGET"
}


class ChatRequest(BaseModel):
    message: str


class IntentRequest(BaseModel):
    message: str


def empty_entities():
    return {
        "title": None,
        "date": None,
        "time": None,
        "day_of_week": None,
        "task_type": None,
        "selected_days": [],
        "category": None,
        "frequency": None,
        "target_per_week": None,
        "target_value": None,
        "unit": None,
        "reminder_enabled": False,
        "reminder_time": None
    }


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


async def call_ollama(messages, format_type=None, options=None):

    payload = {
        "model": MODEL_NAME,
        "messages": messages,
        "stream": False
    }

    if format_type:
        payload["format"] = format_type
        payload["think"] = False

    if options:
        payload["options"] = options

    try:
        async with httpx.AsyncClient(timeout=300.0) as client:

            response = await client.post(
                OLLAMA_URL,
                json=payload
            )

            response.raise_for_status()

            result = response.json()

            return result["message"]["content"]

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


@app.post("/chat")
async def chat(request: ChatRequest):

    if not request.message.strip():
        raise HTTPException(
            status_code=400,
            detail="Message cannot be empty"
        )

    answer = await call_ollama(
        [
            {
                "role": "system",
                "content": (
                    "You are LIFEOS, a helpful personal AI assistant. "
                    "Give clear, concise and useful answers. "
                    "Do not reveal internal reasoning. "
                    "Return only the final answer."
                )
            },
            {
                "role": "user",
                "content": request.message
            }
        ],
        options={
            "temperature": 0.7,
            "num_predict": 256
        }
    )

    return {
        "app": "LIFEOS",
        "model": MODEL_NAME,
        "response": answer
    }


def validate_and_normalize_entities(entities):

    if not isinstance(entities, dict):
        raise ValueError("Entities must be an object")

    result = empty_entities()

    for key in result:
        if key in entities:
            result[key] = entities[key]

    # Text fields
    text_fields = [
        "title",
        "date",
        "time",
        "day_of_week",
        "task_type",
        "category",
        "frequency",
        "unit",
        "reminder_time"
    ]

    for field in text_fields:
        value = result[field]

        if value is not None and not isinstance(value, str):
            result[field] = None

        if isinstance(result[field], str):
            result[field] = result[field].strip() or None

    # Date validation
    if result["date"] is not None:
        try:
            date.fromisoformat(result["date"])
        except ValueError:
            result["date"] = None

    # Time validation
    if result["time"] is not None:
        if not re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", result["time"]):
            result["time"] = None

    if result["reminder_time"] is not None:
        if not re.fullmatch(
            r"(?:[01]\d|2[0-3]):[0-5]\d",
            result["reminder_time"]
        ):
            result["reminder_time"] = None

    # Weekday normalization
    if result["day_of_week"] is not None:
        weekday = result["day_of_week"].upper()

        if weekday in WEEKDAYS:
            result["day_of_week"] = weekday
        else:
            result["day_of_week"] = None

    # Selected weekdays
    selected_days = result["selected_days"]

    if not isinstance(selected_days, list):
        selected_days = []

    normalized_days = []

    for day_name in selected_days:
        if isinstance(day_name, str):
            day_name = day_name.strip().upper()

            if day_name in WEEKDAYS and day_name not in normalized_days:
                normalized_days.append(day_name)

    result["selected_days"] = normalized_days

    # Task type
    if result["task_type"] is not None:
        task_type = result["task_type"].lower()

        if task_type in ALLOWED_TASK_TYPES:
            result["task_type"] = task_type
        else:
            result["task_type"] = None

    # Habit frequency
    if result["frequency"] is not None:
        frequency = result["frequency"].upper()

        if frequency in ALLOWED_HABIT_FREQUENCIES:
            result["frequency"] = frequency
        else:
            result["frequency"] = None

    # Weekly target
    target_per_week = result["target_per_week"]

    if isinstance(target_per_week, int) and not isinstance(
        target_per_week, bool
    ):
        if target_per_week not in range(1, 8):
            result["target_per_week"] = None
    else:
        result["target_per_week"] = None

    # Measurable target
    target_value = result["target_value"]

    if isinstance(target_value, (int, float)) and not isinstance(
        target_value, bool
    ):
        if target_value <= 0:
            result["target_value"] = None
        else:
            result["target_value"] = float(target_value)
    else:
        result["target_value"] = None

    # Reminder enabled
    result["reminder_enabled"] = (
        result["reminder_enabled"] is True
    )

    # Never accept an invalid title
    if result["title"] == "":
        result["title"] = None

    return result


@app.post("/intent")
async def detect_intent(request: IntentRequest):

    if not request.message.strip():
        raise HTTPException(
            status_code=400,
            detail="Message cannot be empty"
        )

    today = datetime.now(TIMEZONE).date()

    current_date = today.isoformat()
    current_day = today.strftime("%A")

    system_prompt = f"""
You are LIFEOS intent classifier.

Current date: {current_date}
Current day: {current_day}
Timezone: Asia/Kolkata (IST, UTC+05:30).

Classify the user's message and return valid JSON only.

REQUIRED JSON STRUCTURE:

{{
    "intent": "unknown",
    "entities": {{
        "title": null,
        "date": null,
        "time": null,
        "day_of_week": null,
        "task_type": null,
        "selected_days": [],
        "category": null,
        "frequency": null,
        "target_per_week": null,
        "target_value": null,
        "unit": null,
        "reminder_enabled": false,
        "reminder_time": null
    }},
    "reply": "Short response",
    "requires_confirmation": false
}}

ALLOWED INTENTS:

create_task,
list_tasks,
complete_task,
delete_task,
create_reminder,
list_reminders,
create_event,
list_events,
create_habit,
general_question,
unknown.

DATE RULES:

- Today means {current_date}.
- Tomorrow means the next calendar date.
- Yesterday means the previous calendar date.
- Resolve weekday expressions using the current date.
- Return dates in YYYY-MM-DD format.
- Return null if no date is specified or implied.
- Never invent a date.

TIME RULES:

- Use 24-hour HH:MM format.
- 7 PM means 19:00.
- 7 AM means 07:00.
- Return null if no time is specified.

TASK RULES:

- Extract the task name into title.
- Use one_time for normal tasks.
- Use weekly for recurring tasks.
- For weekly tasks, use selected_days as an array of weekday names.
- Use uppercase weekday names:
  MONDAY, TUESDAY, WEDNESDAY, THURSDAY,
  FRIDAY, SATURDAY, SUNDAY.
- If only one weekday is specified, also populate day_of_week.
- For complete_task and delete_task, extract the task name.
- Never claim that a task has been created, completed or deleted.

HABIT RULES:

- Extract the habit name into title.
- Extract a suitable category such as HEALTH, FITNESS,
  LEARNING, PRODUCTIVITY or PERSONAL.
- Only use a category when reasonably clear.
- frequency must be one of:
  DAILY, SELECTED_DAYS, WEEKLY_TARGET.
- Every day means DAILY.
- Specific weekdays mean SELECTED_DAYS.
- A target such as four days per week means WEEKLY_TARGET.
- For SELECTED_DAYS, populate selected_days.
- For WEEKLY_TARGET, populate target_per_week.
- Extract measurable quantities into target_value and unit separately.
- target_value MUST be a number, not null, whenever the user specifies
  a measurable quantity.
- Examples:
  "drink 2 litres of water" ->
  title: "drinking water", target_value: 2, unit: "litres".
  "read for 30 minutes" ->
  title: "reading", target_value: 30, unit: "minutes".
  "solve 5 problems" ->
  title: "solving problems", target_value: 5, unit: "problems".
- Do not include the numerical target or its unit in the habit title.
- If no measurable quantity is specified, use null for target_value and unit.
- If the user requests a reminder, set reminder_enabled to true
  and extract reminder_time in HH:MM format.
- Never invent a habit frequency, category, target or reminder time.

REMINDER RULES:

- Extract reminder name into title.
- Extract date and time when specified.
- Never claim a reminder was created.

CALENDAR RULES:

- Extract event name into title.
- Extract date and time when specified.
- Never claim a calendar event was created.

CONFIRMATION RULES:

- delete_task always requires confirmation.
- Read-only requests do not require confirmation.
- Creation requests do not require confirmation.
- Never claim an operation has already been executed.

GENERAL RULES:

- Use general_question for normal questions.
- Use unknown for unclear or unsupported commands.
- Return all required JSON fields.
- Use null for unknown scalar values.
- Use an empty array when no weekdays are specified.
- Return JSON only. Do not include Markdown.
"""

    raw_result = await call_ollama(
        [
            {
                "role": "system",
                "content": system_prompt
            },
            {
                "role": "user",
                "content": request.message
            }
        ],
        format_type="json",
        options={
            "temperature": 0,
            "num_predict": 384
        }
    )

    try:

        parsed_result = json.loads(raw_result)

        if not isinstance(parsed_result, dict):
            raise ValueError("Response must be a JSON object")

        required_fields = {
            "intent",
            "entities",
            "reply",
            "requires_confirmation"
        }

        if not required_fields.issubset(parsed_result):
            raise ValueError("Missing required fields")

        intent = parsed_result["intent"]

        if intent not in ALLOWED_INTENTS:
            raise ValueError("Unsupported intent")

        entities = validate_and_normalize_entities(
            parsed_result["entities"]
        )

        if not isinstance(parsed_result["reply"], str):
            raise ValueError("Invalid reply")

        if not isinstance(parsed_result["requires_confirmation"], bool):
            raise ValueError("Invalid confirmation value")

        # Deterministic confirmation and response handling.
        requires_confirmation = (
            intent == "delete_task"
        )

        replies = {
            "create_task": "I can prepare that task for you.",
            "complete_task": "I can help you mark that task as completed.",
            "delete_task": "Please confirm before I delete that task.",
            "create_reminder": "I can prepare that reminder for you.",
            "create_event": "I can prepare that calendar event for you.",
            "create_habit": "I can prepare that habit for you."
        }

        reply = replies.get(
            intent,
            parsed_result["reply"]
        )

        return {
            "app": "LIFEOS",
            "model": MODEL_NAME,
            "intent": intent,
            "entities": entities,
            "reply": reply,
            "requires_confirmation": requires_confirmation
        }

    except (json.JSONDecodeError, ValueError, TypeError):
        raise HTTPException(
            status_code=502,
            detail="AI returned an invalid intent response"
        )
