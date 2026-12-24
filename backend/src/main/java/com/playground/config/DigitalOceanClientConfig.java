package com.playground.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "inference.mode", havingValue = "live")
public class DigitalOceanClientConfig {
  @Bean
  RestClient digitalOceanClient(InferenceProperties properties, ExecutionProperties limits) {
    requireReadTimeoutCovers(properties.readTimeout(), limits);
    var http = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
    var factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(properties.readTimeout());
    return RestClient.builder()
        .requestFactory(factory)
        .baseUrl("https://inference.do-ai.run/v1")
        .defaultHeaders(headers -> headers.setBearerAuth(properties.modelKey()))
        .build();
  }

  // Spring's JDK request factory applies the read timeout to the whole response, including the
  // streamed body. A shorter value would end long generations before the supervisor deadline.
  static void requireReadTimeoutCovers(Duration readTimeout, ExecutionProperties limits) {
    var longest =
        limits.modelTimeout().compareTo(limits.judgeTimeout()) >= 0
            ? limits.modelTimeout()
            : limits.judgeTimeout();
    if (readTimeout.compareTo(longest) < 0) {
      throw new IllegalStateException(
          "READ_TIMEOUT_SECONDS must be at least the model and judge timeouts.");
    }
  }
}
