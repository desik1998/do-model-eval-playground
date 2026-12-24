package com.playground.model;

public record Params(
    Integer maxOutputTokens,
    Double temperature,
    Double topP,
    Integer topK,
    String reasoningEffort) {
  // DigitalOcean counts reasoning tokens toward max_tokens. In live runs, 1,024 left reasoning
  // models such as GPT-OSS and MiniMax truncated on short prompts. 4,096 is also GPT-OSS's maximum.
  public static final int DEFAULT_OUTPUT_TOKENS = 4096;
  // Playground ceiling below the published maxima, which reach 1M tokens. It bounds cost and keeps
  // most generations inside the five-minute model deadline.
  public static final int OUTPUT_TOKEN_CEILING = 16384;

  public int limit() {
    return maxOutputTokens == null ? DEFAULT_OUTPUT_TOKENS : maxOutputTokens;
  }
}
