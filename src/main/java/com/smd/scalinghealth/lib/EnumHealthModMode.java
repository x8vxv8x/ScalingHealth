package com.smd.scalinghealth.lib;

public enum EnumHealthModMode {
    ADD(0), MULTI(1), MULTI_HALF(1), MULTI_QUARTER(1);

    public final int op;

    EnumHealthModMode(int op) {
        this.op = op;
    }

    public float calculateBonus(float baseHealth, float addedHealth) {
        switch (this) {
            case ADD:
                return addedHealth;
            case MULTI:
                return addedHealth / 20f;
            case MULTI_HALF:
                return addedHealth / (20f + Math.max(0f, baseHealth - 20f) * 0.5f);
            case MULTI_QUARTER:
                return addedHealth / (20f + Math.max(0f, baseHealth - 20f) * 0.75f);
            default:
                throw new IllegalStateException(name());
        }
    }
}
