package com.ma.backend.modules.user.service;

import com.ma.backend.modules.user.entity.User;
import org.springframework.security.oauth2.jwt.Jwt;

public interface UserProvisioningService {

    User resolveOrProvisionFromJwt(Jwt jwt);
}
