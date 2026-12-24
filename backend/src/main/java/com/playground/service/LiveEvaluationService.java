package com.playground.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.playground.client.InferenceClient;
import com.playground.config.EvaluationProperties;
import com.playground.exception.InferenceError;
import com.playground.exception.InferenceException;
import com.playground.model.Alternative;
import com.playground.model.Assessment;
import com.playground.model.Model;
import com.playground.model.Params;
import com.playground.model.Result;
import com.playground.model.Verdict;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "inference.mode", havingValue = "live")
public class LiveEvaluationService implements EvaluationService {
  // The judge must fit its reasoning and assessments of up to seven answers in one response.
  // Reasoning tokens count toward max_tokens, so leave room. At high effort a seven-answer
  // review used about 4,600 tokens. The candidate ceiling does not apply to the judge.
  static final int VERDICT_TOKEN_LIMIT = 65536;
  // The judge cites anonymous candidates as [A], [B]. Only supplied labels are replaced.
  private static final Pattern CANDIDATE_REFERENCE = Pattern.compile("\\[([A-Z])\\]");
  private final InferenceClient client;
  private final ObjectMapper json;
  private final ModelRegistry registry;
  private final String judgeReasoningEffort;
  private final String rubric;

  public LiveEvaluationService(
      InferenceClient client,
      ObjectMapper json,
      ModelRegistry registry,
      EvaluationProperties evaluation)
      throws IOException {
    this.client = client;
    this.json = json;
    this.registry = registry;
    this.judgeReasoningEffort = evaluation.judgeReasoningEffort();
    this.rubric =
        new ClassPathResource("prompts/evaluation.txt").getContentAsString(StandardCharsets.UTF_8);
  }

  @Override
  public Review evaluate(String prompt, List<Result> results, Model judge) {
    var candidates = anonymize(results);
    String payload = buildPayload(prompt, candidates);
    var settings = new Params(verdictTokenLimit(judge), null, null, null, effortFor(judge));
    var request = new InferenceClient.Request(judge, settings, rubric, payload);
    var answer = client.generate(request, part -> {});

    return new Review(parse(answer.text(), candidates), answer.metrics());
  }

  // Sends the configured effort only when the judge accepts it, so a judge change cannot break
  // evaluation with a provider 400.
  String effortFor(Model judge) {
    if (judgeReasoningEffort == null || !judge.reasoningEfforts().contains(judgeReasoningEffort)) {
      return null;
    }
    return judgeReasoningEffort;
  }

  static int verdictTokenLimit(Model judge) {
    return Math.min(VERDICT_TOKEN_LIMIT, judge.publishedOutputLimit());
  }

  private Map<String, Result> anonymize(List<Result> results) {
    var shuffled = new ArrayList<>(results);
    Collections.shuffle(shuffled);
    Map<String, Result> candidates = new LinkedHashMap<>();
    for (Result result : shuffled) {
      String label = String.valueOf((char) ('A' + candidates.size()));
      candidates.put(label, result);
    }
    return candidates;
  }

  private String buildPayload(String prompt, Map<String, Result> candidates) {
    var payload = json.createObjectNode().put("prompt", prompt);
    var responses = payload.putArray("responses");
    candidates.forEach(
        (label, result) -> {
          var metrics = result.metrics();
          responses
              .addObject()
              .put("id", label)
              .put("answer", result.response())
              .put("milliseconds", metrics.responseTimeMs())
              .put("ttftMs", metrics.ttftMs())
              .put("outputTokens", metrics.outputTokens())
              .put("costUSD", metrics.estimatedCostUsd());
        });
    return payload.toString();
  }

  Verdict parse(String text, Map<String, Result> candidates) {
    try {
      String content = text.strip().replaceFirst("^```(?:json)?", "").replaceFirst("```$", "");
      Verdict verdict =
          json.readerFor(Verdict.class)
              .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
              .readValue(content);
      return resolveVerdict(verdict, candidates);
    } catch (JsonProcessingException | IllegalArgumentException | NullPointerException failure) {
      throw new InferenceException(
          InferenceError.INVALID_VERDICT,
          "Evaluator returned an incomplete assessment. Retry evaluation.",
          failure);
    }
  }

  private Verdict resolveVerdict(Verdict verdict, Map<String, Result> candidates) {
    var assessments = resolveAssessments(verdict.assessments(), candidates);
    var alternatives = resolveAlternatives(verdict, candidates);
    String qualityWinner =
        verdict.qualityWinner() == null ? null : modelId(verdict.qualityWinner(), candidates);
    String recommended =
        verdict.recommended() == null ? null : modelId(verdict.recommended(), candidates);

    return new Verdict(
        names(verdict.similarities(), candidates),
        names(verdict.differences(), candidates),
        names(verdict.contradictions(), candidates),
        assessments,
        qualityWinner,
        name(Objects.requireNonNull(verdict.qualityReason()), candidates),
        recommended,
        name(Objects.requireNonNull(verdict.reason()), candidates),
        alternatives);
  }

  private List<String> names(List<String> findings, Map<String, Result> candidates) {
    return findings.stream().map(finding -> name(finding, candidates)).toList();
  }

  // Replaces [A] with the model's display name after judging, so the judge stays blind to identity
  // while readers see which model each finding is about.
  String name(String prose, Map<String, Result> candidates) {
    return CANDIDATE_REFERENCE
        .matcher(Objects.requireNonNull(prose))
        .replaceAll(
            reference -> {
              var result = candidates.get(reference.group(1));
              return result == null
                  ? Matcher.quoteReplacement(reference.group())
                  : Matcher.quoteReplacement(registry.get(result.modelId()).name());
            });
  }

  private List<Assessment> resolveAssessments(
      List<Assessment> assessments, Map<String, Result> candidates) {
    var seen = new HashSet<String>();
    var resolved = new ArrayList<Assessment>();
    for (Assessment assessment : assessments) {
      if (!seen.add(assessment.modelId())) {
        throw new IllegalArgumentException("Duplicate candidate assessment.");
      }
      resolved.add(
          new Assessment(
              modelId(assessment.modelId(), candidates),
              name(Objects.requireNonNull(assessment.strength()), candidates),
              name(Objects.requireNonNull(assessment.limitation()), candidates)));
    }
    if (!seen.equals(candidates.keySet())) {
      throw new IllegalArgumentException("Missing candidate assessment.");
    }
    return List.copyOf(resolved);
  }

  private List<Alternative> resolveAlternatives(Verdict verdict, Map<String, Result> candidates) {
    var resolved = new ArrayList<Alternative>();
    for (Alternative alternative : verdict.alternatives()) {
      String label = Objects.requireNonNull(alternative.modelId());
      if (!label.equals(verdict.recommended())) {
        resolved.add(
            new Alternative(
                modelId(label, candidates),
                name(Objects.requireNonNull(alternative.reason()), candidates)));
      }
    }
    return List.copyOf(resolved);
  }

  private String modelId(String label, Map<String, Result> candidates) {
    Result result = candidates.get(label);
    if (result == null) {
      throw new IllegalArgumentException("Unknown candidate identifier.");
    }
    return result.modelId();
  }
}
