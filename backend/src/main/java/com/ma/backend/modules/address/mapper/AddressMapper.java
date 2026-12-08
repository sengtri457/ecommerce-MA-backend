package com.ma.backend.modules.address.mapper;

import com.ma.backend.modules.address.dto.request.AddressRequest;
import com.ma.backend.modules.address.dto.response.AddressResponse;
import com.ma.backend.modules.address.entity.UserAddress;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface AddressMapper {

    GeometryFactory geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);


    @Mapping(target = "location", expression = "java(toPoint(request.getLatitude(), request.getLongitude()))")
    UserAddress toEntity(AddressRequest request);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "default", ignore = true)
    @Mapping(target = "response.location", expression = "java(toPoint(request.getLatitude(), request.getLongitude()))")
    void toUpdateEntity(AddressRequest request, @MappingTarget UserAddress response);

    @Mapping(target = "latitude", expression = "java(address.getLocation() != null ? address.getLocation().getY() : null)")
    @Mapping(target = "longitude", expression = "java(address.getLocation() != null ? address.getLocation().getX() : null)")
    AddressResponse toResponse(UserAddress address);

    default Point toPoint(Double latitude, Double longitude) {
        if (latitude == null || longitude == null) {
            return null;
        }

        return geometryFactory.createPoint(new Coordinate(longitude, latitude));
    }
}
