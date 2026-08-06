package com.example.demo.dto.request;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record ReportRequest(
    @NotBlank(message = "신고 사유는 필수입니다.") String reason,
    @Size(max = 1000, message = "상세 내용은 1000자 이하여야 합니다.") String detail
) {}
