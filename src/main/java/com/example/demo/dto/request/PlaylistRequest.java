package com.example.demo.dto.request;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record PlaylistRequest(
    @NotBlank(message = "재생목록 이름은 필수입니다.")
    @Size(max = 100, message = "재생목록 이름은 100자 이하여야 합니다.")
    String name
) {}
