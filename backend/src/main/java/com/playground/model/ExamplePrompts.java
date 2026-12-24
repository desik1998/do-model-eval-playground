package com.playground.model;

import java.util.List;

public final class ExamplePrompts {
  private ExamplePrompts() {}

  public static final String CART =
      "Explain eventual consistency using a shopping cart in under 60 words. Include one way to"
          + " avoid a stale read.";
  public static final String SUPPORT =
      "Reply to a customer whose order is three days late. Apologize, offer 10% off their next"
          + " order and avoid promising a delivery date. Keep it under 50 words.";
  public static final String CODE =
      "Write a Python function that removes duplicates from a list while preserving order. Explain"
          + " its time complexity.";
  public static final List<String> PROMPTS = List.of(CART, SUPPORT, CODE);
}
