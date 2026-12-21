# Spring AI integration note

The backend currently uses Spring Boot 3.5.7. Select a Spring AI release whose official compatibility matrix supports this Boot line, import that release's BOM, then add its OpenAI model and pgvector vector-store starters using official artifact coordinates. Do not mix Spring AI generations or guess versions.

Required settings: model provider credentials from secret manager, chat model, embedding model, embedding dimensions matching the model, DB connection and source allow-list. Keep RAG disabled until dependencies, pgvector extension, dimensions and endpoint are integration-tested.

The supplied application-rag.yml is a configuration template, not proof that Spring AI dependencies are already present.
