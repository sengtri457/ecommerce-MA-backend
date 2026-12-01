package com.ma.backend.modules.catalog.mapper;

import com.ma.backend.modules.catalog.dto.request.DepartmentRequest;
import com.ma.backend.modules.catalog.dto.response.DepartmentResponse;
import com.ma.backend.modules.catalog.entity.Department;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface DepartmentMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "slug", ignore = true)
    @Mapping(target = "displayOrder", ignore = true)
    Department toEntity(DepartmentRequest request);

    @Mapping(target = "categories", ignore = true)
    DepartmentResponse toResponse(Department department);

    @Mapping(target = "id" , ignore = true)
    @Mapping(target = "slug", ignore = true)
    @Mapping(target = "displayOrder", ignore = true)
    void updateEntity(DepartmentRequest request, @MappingTarget Department department);
}