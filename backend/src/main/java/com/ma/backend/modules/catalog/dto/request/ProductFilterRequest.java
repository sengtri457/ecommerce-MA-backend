package com.ma.backend.modules.catalog.dto.request;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
public class ProductFilterRequest extends BaseProductFilterRequest {

    private Boolean isNew;
    private Boolean isFeatured;
    private Boolean active;
    private List<String> sizes = new ArrayList<>();
    private List<String> colors = new ArrayList<>();
    private Boolean inStock;
}

