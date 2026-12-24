package com.playground.controller;

import com.playground.dto.response.PlaygroundResponse;
import com.playground.dto.response.PlaygroundResponse.ModelResponse;
import com.playground.model.ParameterConstraints;
import com.playground.service.ModelRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/playground")
public class PlaygroundController {
  private final PlaygroundResponse playground;

  public PlaygroundController(ModelRegistry registry) {
    var catalog = registry.catalog();
    playground =
        new PlaygroundResponse(
            ParameterConstraints.STANDARD,
            catalog.models().stream().map(ModelResponse::from).toList());
  }

  @GetMapping
  public PlaygroundResponse getPlayground() {
    return playground;
  }
}
