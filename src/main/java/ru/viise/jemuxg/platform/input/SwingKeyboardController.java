package ru.viise.jemuxg.platform.input;

import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.Map;
import java.util.Objects;
import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.KeypadKey;
import ru.viise.jemuxg.core.input.SimpleController;

/**
 * Клавиатура для контроллера.
 * <p>
 * Стрелки - джойстик, Z/A/Space - A (на Atari 2600 - fire),
 * X/S - B, Enter - Start, Shift/Backspace - Select.
 * Цифры 0-9 (верхний ряд и numpad) - клавиатура ColecoVision,
 * numpad * - «*», numpad + - «#».</p>
 */
public final class SwingKeyboardController extends KeyAdapter {

    private static final Map<Integer, Button> BINDINGS = Map.ofEntries(
            Map.entry(KeyEvent.VK_UP, Button.UP),
            Map.entry(KeyEvent.VK_DOWN, Button.DOWN),
            Map.entry(KeyEvent.VK_LEFT, Button.LEFT),
            Map.entry(KeyEvent.VK_RIGHT, Button.RIGHT),
            Map.entry(KeyEvent.VK_Z, Button.A),
            Map.entry(KeyEvent.VK_A, Button.A),
            Map.entry(KeyEvent.VK_SPACE, Button.A),
            Map.entry(KeyEvent.VK_X, Button.B),
            Map.entry(KeyEvent.VK_S, Button.B),
            Map.entry(KeyEvent.VK_ENTER, Button.START),
            Map.entry(KeyEvent.VK_SHIFT, Button.SELECT),
            Map.entry(KeyEvent.VK_BACK_SPACE, Button.SELECT));

    private static final Map<Integer, KeypadKey> KEYPAD_BINDINGS = Map.ofEntries(
            Map.entry(KeyEvent.VK_0, KeypadKey.KEY_0),
            Map.entry(KeyEvent.VK_1, KeypadKey.KEY_1),
            Map.entry(KeyEvent.VK_2, KeypadKey.KEY_2),
            Map.entry(KeyEvent.VK_3, KeypadKey.KEY_3),
            Map.entry(KeyEvent.VK_4, KeypadKey.KEY_4),
            Map.entry(KeyEvent.VK_5, KeypadKey.KEY_5),
            Map.entry(KeyEvent.VK_6, KeypadKey.KEY_6),
            Map.entry(KeyEvent.VK_7, KeypadKey.KEY_7),
            Map.entry(KeyEvent.VK_8, KeypadKey.KEY_8),
            Map.entry(KeyEvent.VK_9, KeypadKey.KEY_9),
            Map.entry(KeyEvent.VK_NUMPAD0, KeypadKey.KEY_0),
            Map.entry(KeyEvent.VK_NUMPAD1, KeypadKey.KEY_1),
            Map.entry(KeyEvent.VK_NUMPAD2, KeypadKey.KEY_2),
            Map.entry(KeyEvent.VK_NUMPAD3, KeypadKey.KEY_3),
            Map.entry(KeyEvent.VK_NUMPAD4, KeypadKey.KEY_4),
            Map.entry(KeyEvent.VK_NUMPAD5, KeypadKey.KEY_5),
            Map.entry(KeyEvent.VK_NUMPAD6, KeypadKey.KEY_6),
            Map.entry(KeyEvent.VK_NUMPAD7, KeypadKey.KEY_7),
            Map.entry(KeyEvent.VK_NUMPAD8, KeypadKey.KEY_8),
            Map.entry(KeyEvent.VK_NUMPAD9, KeypadKey.KEY_9),
            Map.entry(KeyEvent.VK_MULTIPLY, KeypadKey.STAR),
            Map.entry(KeyEvent.VK_ADD, KeypadKey.HASH));

    private final SimpleController controller;

    public SwingKeyboardController(SimpleController controller) {
        this.controller = Objects.requireNonNull(controller, "controller");
    }

    @Override
    public void keyPressed(KeyEvent event) {
        if (handleKeyPressed(event.getKeyCode())) {
            event.consume();
        }
    }

    @Override
    public void keyReleased(KeyEvent event) {
        if (handleKeyReleased(event.getKeyCode())) {
            event.consume();
        }
    }

    /**
     * Обрабатывает нажатие клавиши для AWT-событий.
     *
     * @return {@code true}, если клавиша привязана к контроллеру
     */
    public boolean handleKeyPressed(int keyCode) {
        Button button = BINDINGS.get(keyCode);
        if (button != null) {
            controller.press(button);
            return true;
        }
        KeypadKey key = KEYPAD_BINDINGS.get(keyCode);
        if (key != null) {
            controller.pressKey(key);
            return true;
        }
        return false;
    }

    /**
     * Обрабатывает отпускание клавиши для AWT-событий.
     *
     * @return {@code true}, если клавиша привязана к контроллеру
     */
    public boolean handleKeyReleased(int keyCode) {
        Button button = BINDINGS.get(keyCode);
        if (button != null) {
            controller.release(button);
            return true;
        }
        KeypadKey key = KEYPAD_BINDINGS.get(keyCode);
        if (key != null) {
            controller.releaseKey(key);
            return true;
        }
        return false;
    }

    /**
     * Сбрасывает все нажатые клавиши и кнопки.
     */
    public void releaseAll() {
        controller.releaseAll();
    }

    /**
     * Двигает положение paddle, если удерживаются стрелки
     * влево/вправо. Вызывается из цикла эмуляции перед кадром.
     */
    public void advancePaddle() {
        int delta = 0;
        // На реальном paddle увеличивать позицию соответствовало
        // движению влево; для спиннера это направление вправо.
        if (controller.pressed(Button.LEFT)) {
            delta += 16;
        }
        if (controller.pressed(Button.RIGHT)) {
            delta -= 16;
        }
        if (delta != 0) {
            controller.advancePaddle(delta);
        }
    }
}
