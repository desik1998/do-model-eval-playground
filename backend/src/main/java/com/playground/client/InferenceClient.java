package com.playground.client;

import com.playground.model.Answer;
import com.playground.model.Comparison;
import com.playground.model.Model;
import com.playground.model.Params;
import java.util.function.Consumer;

public interface InferenceClient {
  record Request(Model model, Params settings, String system, String prompt) {}

  default boolean scripted() {
    return false;
  }

  default void validate(Comparison comparison) {}

  Answer generate(Request request, Consumer<String> onToken);
}
