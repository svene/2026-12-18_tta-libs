package io.github.svene.tta.devit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;

public record Table(@NotBlank String name, @Max(2) int seats) {
}
