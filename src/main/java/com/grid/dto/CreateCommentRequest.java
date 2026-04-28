package com.grid.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateCommentRequest {

    @NotNull(message = "authorId is required")
    private Long authorId;

    @NotNull(message = "authorIsBot is required")
    private Boolean authorIsBot;

    @NotBlank(message = "content must not be blank")
    private String content;

    @NotNull(message = "depthLevel is required")
    private Integer depthLevel;
}
