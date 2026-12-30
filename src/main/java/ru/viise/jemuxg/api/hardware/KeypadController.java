package ru.viise.jemuxg.api.hardware;

/**
 * Контроллер с цифровой клавиатурой (ColecoVision).
 */
public interface KeypadController {

    /**
     * @param key клавиша клавиатуры контроллера
     * @return {@code true}, если клавиша сейчас нажата
     */
    boolean keyPressed(KeypadKey key);
}
