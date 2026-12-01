package com.ma.backend.modules.catalog.dto.request;

import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
public class AdminDeletedProductFilterRequest extends BaseProductFilterRequest {
    private Instant deletedFrom;
    private Instant deletedTo;
}
