package com.ma.backend.modules.catalog.service.impl;

import com.ma.backend.modules.catalog.dto.request.ReorderRequest;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CatalogServiceImplTest {

    @Test
    void reorderMethodsDeclareReadWriteTransactionalAnnotations() throws NoSuchMethodException {
        assertReadWriteTransactional(CatalogServiceImpl.class.getMethod("reorderDepartments", ReorderRequest.class));
        assertReadWriteTransactional(CatalogServiceImpl.class.getMethod("reorderCategories", UUID.class, ReorderRequest.class));
    }

    private void assertReadWriteTransactional(Method method) {
        Transactional tx = method.getAnnotation(Transactional.class);
        assertNotNull(tx, () -> method.getName() + " must declare @Transactional");
        assertFalse(tx.readOnly(), () -> method.getName() + " must be read-write");
    }
}
