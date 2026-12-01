package com.ma.backend.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Getter
@Setter
public class ProductMultipartRequest {

    @NotNull
    @Valid
    private ProductRequest product;

    @ArraySchema(
            schema = @Schema(
                    type = "string",
                    format = "binary"
            )
    )
    private List<MultipartFile> images;
}