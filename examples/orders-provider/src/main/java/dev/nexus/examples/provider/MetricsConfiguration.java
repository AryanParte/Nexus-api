package dev.nexus.examples.provider;

import io.micrometer.core.instrument.config.MeterFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MetricsConfiguration {
  // Handler templates are used by Spring; these ceilings also bound unexpected framework tags.
  @Bean
  MeterFilter uriBudget() {
    return MeterFilter.maximumAllowableTags("http.server.requests", "uri", 100, MeterFilter.deny());
  }

  @Bean
  MeterFilter methodBudget() {
    return MeterFilter.maximumAllowableTags(
        "http.server.requests", "method", 10, MeterFilter.deny());
  }

  @Bean
  MeterFilter statusBudget() {
    return MeterFilter.maximumAllowableTags(
        "http.server.requests", "status", 20, MeterFilter.deny());
  }

  @Bean
  MeterFilter exceptionBudget() {
    return MeterFilter.maximumAllowableTags(
        "http.server.requests", "exception", 10, MeterFilter.deny());
  }
}
