package com.devraj2000.coding.coding.drg;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MsDrgAssignmentServiceTest {
    @Test
    void rejectsMalformedDrgBeforeTouchingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var service = new MsDrgAssignmentService(jdbc, new ObjectMapper());
        var result = new MsDrgAssignmentService.GrouperResult(
                "TruCode", "not-configured", "12A", "Invalid", null, null,
                null, null, null, null, null, "A00.0", List.of(), List.of(),
                null, null, "PROPOSED", "test", null);

        assertThrows(IllegalArgumentException.class, () -> service.recordResult(
                java.util.UUID.randomUUID(), java.util.UUID.randomUUID(),
                java.util.UUID.randomUUID(), null, result));
        verifyNoInteractions(jdbc);
    }
}
