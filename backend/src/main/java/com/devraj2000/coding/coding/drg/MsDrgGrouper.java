package com.devraj2000.coding.coding.drg;

/**
 * Contract for a licensed, versioned MS-DRG grouper.
 *
 * Implementations must use an approved grouper runtime/API and return its
 * unmodified provenance. AI-generated codes must never be treated as a grouper.
 */
public interface MsDrgGrouper {
    String provider();
    boolean isAvailable();
    MsDrgGroupingResult group(MsDrgGroupingRequest request);
}
