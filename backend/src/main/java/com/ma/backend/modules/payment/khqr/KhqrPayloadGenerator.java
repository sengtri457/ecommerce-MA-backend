package com.ma.backend.modules.payment.khqr;

public interface KhqrPayloadGenerator {

    GeneratedKhqr generateDynamicKhqr(KhqrGenerationRequest request);
}
