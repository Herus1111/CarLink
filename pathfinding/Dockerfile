FROM python:3.12-slim AS base
WORKDIR /app
COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY algorithms.py main.py ./

# --- Tests, only built on request: docker build --target test ./pathfinding ---
FROM base AS test
RUN pip install --no-cache-dir pytest==8.4.0
COPY test_algorithms.py ./
RUN pytest -v

# --- The service itself. The last stage is what "docker compose" builds ---
FROM base
EXPOSE 8000
# 0.0.0.0 so the backend container can reach it inside the Docker network
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000"]
