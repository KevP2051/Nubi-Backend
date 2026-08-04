package com.numi.modules.notification.entity;

public enum NotificationType {

    BUDGET_THRESHOLD("Presupuesto cerca del límite"),

    BUDGET_EXCEEDED("Presupuesto excedido"),

    UPCOMING_RECURRING("Gasto recurrente próximo"),

    RECURRING_PENDING("Movimientos por confirmar"),

    SAVINGS_GOAL_REACHED("Meta alcanzada"),

    SAVINGS_GOAL_REMINDER("Recordatorio de ahorro"),

    NEW_PERIOD("Nuevo período");

    private final String label;

    NotificationType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
