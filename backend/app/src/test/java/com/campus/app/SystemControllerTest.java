package com.campus.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.campus.app.controller.SystemController;
import org.junit.jupiter.api.Test;

class SystemControllerTest {

    @Test
    void healthReturnsOk() {
        assertEquals("ok", new SystemController().health().get("status"));
    }
}
