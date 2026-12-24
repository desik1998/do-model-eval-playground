package com.playground.service;

import com.playground.client.MockInferenceClient;
import com.playground.model.Alternative;
import com.playground.model.Assessment;
import com.playground.model.ExamplePrompts;
import com.playground.model.Model;
import com.playground.model.Result;
import com.playground.model.Verdict;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "inference.mode", havingValue = "mock")
public class MockEvaluationService implements EvaluationService {
  private final ModelRegistry registry;

  public MockEvaluationService(ModelRegistry registry) {
    this.registry = registry;
  }

  @Override
  public Review evaluate(String prompt, List<Result> results, Model judge) {
    MockInferenceClient.pause(540);
    var grades =
        results.stream()
            .map(r -> Map.entry(r.modelId(), MockInferenceClient.style(registry.get(r.modelId()))))
            .toList();
    boolean cart = prompt.equals(ExamplePrompts.CART), code = prompt.equals(ExamplePrompts.CODE);
    String gap =
        cart
            ? "No way to avoid a stale read."
            : code ? "The set loses insertion order." : "Promises a delivery date.";
    String keyPoint =
        cart
            ? "explains convergence and how to read the latest update"
            : code
                ? "preserves order and explains expected linear time"
                : "apologizes, offers the discount and avoids promising a date";
    var rows =
        grades.stream()
            .map(
                e ->
                    new Assessment(
                        e.getKey(),
                        switch (e.getValue()) {
                          case 0 -> "Brief and direct.";
                          case 1 -> "It " + keyPoint + ".";
                          default ->
                              cart
                                  ? "Gives a precise version-based read strategy."
                                  : code
                                      ? "Explains lookup time and extra space."
                                      : "Acknowledges frustration and suggests a next step.";
                        },
                        switch (e.getValue()) {
                          case 0 -> gap;
                          case 1 ->
                              cart
                                  ? "Assumes the primary is available."
                                  : code
                                      ? "Does not cover unhashable values."
                                      : "The tone is fairly direct.";
                          default -> "Uses more words than the shorter replies.";
                        }))
            .toList();
    int max = grades.stream().mapToInt(Map.Entry::getValue).max().orElse(0);
    var top = grades.stream().filter(e -> e.getValue() == max && max > 0).toList();
    String quality = top.size() == 1 ? top.getFirst().getKey() : null;
    var pick =
        results.stream()
            .filter(r -> MockInferenceClient.style(registry.get(r.modelId())) > 0)
            .min(Comparator.comparing(r -> r.metrics().estimatedCostUsd()))
            .map(Result::modelId)
            .orElse(null);
    boolean weak = grades.stream().anyMatch(g -> g.getValue() == 0);
    var omitted =
        grades.stream()
            .filter(e -> e.getValue() == 0)
            .map(e -> registry.get(e.getKey()).name())
            .toList();
    String missing =
        cart
            ? "omits the stale-read prevention step."
            : code ? "loses insertion order." : "promises a delivery date.";
    var diff =
        weak
            ? String.join(" and ", omitted) + (omitted.size() > 1 ? " each " : " ") + missing
            : top.size() == grades.size()
                ? "These sample replies follow the same approach."
                : cart
                    ? "One reads from the primary. Another waits for a version to arrive."
                    : code
                        ? "A compact dictionary solution trades explicit steps for brevity."
                        : "The longer reply acknowledges the customer’s frustration more"
                            + " explicitly.";
    String why =
        quality == null
            ? "No unique winner on the requested criteria."
            : rows.stream()
                .filter(a -> a.modelId().equals(quality))
                .findFirst()
                .orElseThrow()
                .strength();
    var alt =
        quality != null && !quality.equals(pick)
            ? List.of(new Alternative(quality, why))
            : List.<Alternative>of();
    return new Review(
        new Verdict(
            List.of(
                cart
                    ? "All describe a temporary difference between two cart views."
                    : code
                        ? "All use Python hash-based collections."
                        : "All acknowledge the delay and offer 10% off."),
            List.of(diff),
            List.of(),
            rows,
            quality,
            why,
            pick,
            pick == null
                ? "No sample meets all the requirements."
                : "It " + keyPoint + " at the lowest estimated cost among the qualifying replies.",
            alt),
        null);
  }
}
