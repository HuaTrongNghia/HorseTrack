package com.horsetrack.equinecare.modules.finance.event;

/** Verified protocol or supplemental invoice payment; recovery must still be clinically confirmed. */
public record ProtocolPaymentSettledEvent(Integer protocolId) {
}
