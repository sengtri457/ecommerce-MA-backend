package com.ma.backend.modules.catalog.converter;

import com.ma.backend.modules.catalog.dto.request.ProductRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class StringToProductRequestConverter implements Converter<String, ProductRequest> {

    private final ObjectMapper objectMapper;

    @Override
    public ProductRequest convert(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }

        try {
            return objectMapper.readValue(source, ProductRequest.class);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Invalid JSON format for product.", ex);
        }
    }
}
