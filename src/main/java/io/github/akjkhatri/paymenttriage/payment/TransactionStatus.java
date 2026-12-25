package io.github.akjkhatri.paymenttriage.payment;

public enum TransactionStatus {
    APPROVED,
    DECLINED,
    /** No answer arrived in time, so the issuer may or may not have taken the money. */
    TIMED_OUT,
    /** Timed out, then reversed after a person approved it. */
    REVERSED
}
