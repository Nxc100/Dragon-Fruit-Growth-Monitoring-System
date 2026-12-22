package cn.dragonfruit.growth.plant;

import cn.dragonfruit.growth.api.Problem;

public enum Stage {
    SEEDLING, VEGETATIVE, BUD_DIFFERENTIATION, FLOWERING, FRUIT_SET, HARVEST;

    public static Stage read(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw Problem.invalid("生长阶段无效");
        }
    }
}
