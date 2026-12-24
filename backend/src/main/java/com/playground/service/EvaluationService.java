package com.playground.service;

import com.playground.model.Metrics;
import com.playground.model.Model;
import com.playground.model.Result;
import com.playground.model.Verdict;
import java.util.List;

public interface EvaluationService {
  record Review(Verdict verdict, Metrics usage) {}

  Review evaluate(String prompt, List<Result> results, Model judge);
}
