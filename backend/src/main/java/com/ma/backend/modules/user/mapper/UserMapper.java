package com.ma.backend.modules.user.mapper;

import com.ma.backend.modules.user.dto.response.UserResponse;
import com.ma.backend.modules.user.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(source = "active", target = "active")
    @Mapping(target = "ordersCount", ignore = true)
    @Mapping(target = "wishlistCount", ignore = true)
    @Mapping(target = "addressesCount", ignore = true)
    UserResponse toResponse(User user);
}
