package com.playground.client;

import static com.playground.model.ExamplePrompts.CART;
import static com.playground.model.ExamplePrompts.PROMPTS;
import static com.playground.model.ExamplePrompts.SUPPORT;

import com.playground.exception.InferenceError;
import com.playground.exception.InferenceException;
import com.playground.exception.InvalidComparisonException;
import com.playground.model.Answer;
import com.playground.model.Comparison;
import com.playground.model.Metrics;
import com.playground.model.Model;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "inference.mode", havingValue = "mock")
public class MockInferenceClient implements InferenceClient {
  @Override
  public boolean scripted() {
    return true;
  }

  @Override
  public void validate(Comparison request) {
    if (!PROMPTS.contains(request.prompt())) {
      throw new InvalidComparisonException(
          "Choose a sample prompt. Custom prompts require live mode.");
    }
  }

  public static int style(Model m) {
    if (m.id().contains("flash") || m.id().contains("oss-120b")) {
      return 0;
    }
    if (m.id().contains("qwen") || m.id().contains("v4-pro")) {
      return 1;
    }
    return 2;
  }

  @Override
  public Answer generate(Request request, Consumer<String> delta) {
    var model = request.model();
    var prompt = request.prompt();
    int i = style(model);
    String text =
        switch (prompt) {
          case CART ->
              List.of(
                      "You add a book on your phone, but your laptop briefly shows an empty cart."
                          + " Servers keep separate copies. Once updates stop and the copies sync,"
                          + " both devices show the same items.",
                      "Your phone adds a book to one server. Your laptop reads another copy before"
                          + " the update arrives, so the cart looks empty. If changes stop, the"
                          + " copies eventually agree. **Read from the primary server** to see your"
                          + " latest edit.",
                      "A book appears in your cart on your phone before your laptop sees it. Each"
                          + " server has a copy. If writes stop, those copies eventually agree. To"
                          + " avoid a stale read, have your app **wait for a replica to reach the"
                          + " version returned by your write** before displaying the cart.")
                  .get(i);
          case SUPPORT ->
              List.of(
                      "We’re sorry your package is three days late. It will arrive tomorrow. Please"
                          + " enjoy 10% off your next order.",
                      "I’m sorry your order is three days late. Please accept **10% off your next"
                          + " order**. Share your order number and I’ll check the latest tracking"
                          + " update for you.",
                      "I’m sorry you’ve waited three extra days. I know how frustrating that is."
                          + " We’d like to offer **10% off your next order**. Could you send your"
                          + " order number so I can check the tracking details?")
                  .get(i);
          default ->
              List.of(
                      "~~~python\n"
                          + "def unique(items):\n"
                          + "    return list(set(items))\n"
                          + "~~~\n"
                          + "Expected time is **O(n)**.",
                      "~~~python\n"
                          + "def unique(items):\n"
                          + "    return list(dict.fromkeys(items))\n"
                          + "~~~\n"
                          + "A dictionary keeps insertion order. For hashable items this takes"
                          + " **O(n)** time on average.",
                      "~~~python\n"
                          + "def unique(items):\n"
                          + "    seen = set()\n"
                          + "    result = []\n"
                          + "    for item in items:\n"
                          + "        if item not in seen:\n"
                          + "            seen.add(item)\n"
                          + "            result.append(item)\n"
                          + "    return result\n"
                          + "~~~\n"
                          + "For hashable items, each lookup takes constant time on average. Total"
                          + " expected time is **O(n)** with **O(n)** extra space.")
                  .get(i);
        };
    long first = List.of(230, 310, 430).get(i), time = List.of(1360, 2020, 2850).get(i);
    String[] chunks = text.split("(?<=\\s)");
    pause(first);
    for (String chunk : chunks) {
      delta.accept(chunk);
      pause((time - first) / chunks.length);
    }
    int in = (prompt.length() + 3) / 4, out = (text.length() + 3) / 4;
    return new Answer(text, new Metrics(first, time, in, out, model.price(in, out)));
  }

  public static void pause(long ms) {
    try {
      Thread.sleep(ms);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new InferenceException(InferenceError.TIMEOUT, "Request timed out.");
    }
  }
}
