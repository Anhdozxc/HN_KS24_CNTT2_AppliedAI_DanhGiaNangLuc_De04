package vn.rikkei.jobmatch.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MatchRequest(
        @NotBlank(message = "cv là bắt buộc")
        @Size(min = 50, max = 6000, message = "cv phải từ 50 đến 6000 ký tự")
        String cv,
        @Min(value = 1, message = "limit tối thiểu là 1")
        @Max(value = 5, message = "limit tối đa là 5")
        Integer limit) {
}
