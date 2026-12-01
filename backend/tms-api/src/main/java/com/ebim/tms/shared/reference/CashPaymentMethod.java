package com.ebim.tms.shared.reference;

/**
 * How a customer pays for an order on delivery (V93, ADR-041). Mirrors
 * {@code ck_order_cash_on_delivery_methods} and {@code ck_cod_collection_method}. Shared because the
 * order says which are accepted ({@code orders}) and the collection says which was used
 * ({@code planning}); neither module may import the other.
 */
public enum CashPaymentMethod {

    /** Bills and coins, handed to the driver. */
    CASH,

    /** A bank transfer to the company's account, shown to the driver. */
    TRANSFER,

    /** A mobile-wallet payment (Yape, Plin in Peru) to the company's number, shown to the driver. */
    YAPE_PLIN,

    /** A cheque handed to the driver. */
    CHECK,

    /** No money: the goods were left on the customer's account. Covers the order; collects nothing. */
    CREDIT;

    /** Money changed hands - every method but {@link #CREDIT}. */
    public boolean isMoney() {
        return this != CREDIT;
    }

    /**
     * The driver physically holds it and must hand it in at the end of the route: cash and cheques.
     * A transfer or a wallet payment went straight to the company.
     */
    public boolean isHandedIn() {
        return this == CASH || this == CHECK;
    }

    /** The word a Spanish-speaking customer or driver reads: «Efectivo», «Yape/Plin»... */
    public String label() {
        return switch (this) {
            case CASH -> "Efectivo";
            case TRANSFER -> "Transferencia";
            case YAPE_PLIN -> "Yape/Plin";
            case CHECK -> "Cheque";
            case CREDIT -> "Crédito";
        };
    }
}
