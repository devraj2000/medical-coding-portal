package com.devraj2000.coding.encoder.trucode;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TruCodeCptReferencePersistenceServiceTest {
    @Test
    void returnsVerifiedTruCodeDescriptionWithoutCachingWhenPersistenceIsDisabled() {
        TruCodeCodeService truCode = mock(TruCodeCodeService.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LocalDate date = LocalDate.of(2026, 10, 1);
        when(truCode.getDescription("99213", "CPT4", date)).thenReturn(
                Map.of("value", "99213", "short_description", "Office/outpatient visit"));

        var service = new TruCodeCptReferencePersistenceService(truCode, jdbc, false);
        var result = service.lookupAndCache("99213", date).orElseThrow();

        assertEquals("99213", result.code());
        assertEquals("Office/outpatient visit", result.description());
        assertFalse(result.persisted());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsTruCodeResponseForDifferentCode() {
        TruCodeCodeService truCode = mock(TruCodeCodeService.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LocalDate date = LocalDate.of(2026, 10, 1);
        when(truCode.getDescription("99213", "CPT4", date))
                .thenReturn(Map.of("value", "99214", "short_description", "Different code"));

        var service = new TruCodeCptReferencePersistenceService(truCode, jdbc, false);
        assertThrows(IllegalStateException.class, () -> service.lookupAndCache("99213", date));
        verifyNoInteractions(jdbc);
    }

    @Test
    void requiresServiceDateBeforeVendorCall() {
        TruCodeCodeService truCode = mock(TruCodeCodeService.class);
        var service = new TruCodeCptReferencePersistenceService(truCode, mock(JdbcTemplate.class), false);
        assertThrows(IllegalArgumentException.class, () -> service.lookupAndCache("99213", null));
        verifyNoInteractions(truCode);
    }
}
