package com.devraj2000.coding.encoder.trucode;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TruCodeEncoderAdapterTest {

    private final TruCodeEncoderAdapter adapter = new TruCodeEncoderAdapter();

    @Test
    void advertisesOnlyCapabilitiesThatAreActuallyImplemented() {
        var capabilities = adapter.capabilities();

        assertEquals("TruCode", capabilities.vendor());
        assertFalse(capabilities.codeSearch());
        assertFalse(capabilities.codeReferences());
        assertFalse(capabilities.codingEdits());
        assertFalse(capabilities.drgAnalysis());
        assertTrue(capabilities.supportedCodeSystems().isEmpty());
    }

    @Test
    void unsupportedOperationsFailExplicitlyRatherThanPretendingToWork() {
        assertThrows(UnsupportedOperationException.class,
                () -> adapter.searchCodes(null));
        assertThrows(UnsupportedOperationException.class,
                () -> adapter.getCodeReference(null));
        assertThrows(UnsupportedOperationException.class,
                () -> adapter.runEdits(null));
        assertThrows(UnsupportedOperationException.class,
                () -> adapter.analyseDrg(null));
    }
}
