package autominer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import org.lwjgl.glfw.GLFW;

public class AutoMiner implements ClientModInitializer {
    private static final int INTERVAL = 13 * 60 * 20; // 13 минут в тиках
    private static final String[] PHASE_WORDS = {"незер", "крепость"};

    private enum State { MINING, SNEAK, WAIT_MENU, RESUME }

    private State state = State.MINING;
    private boolean enabled = false;
    private int timer = 0;
    private int wait = 0;
    private int attempts = 0;

    @Override
    public void onInitializeClient() {
        KeyBinding toggle = key("key.autominer.toggle", GLFW.GLFW_KEY_K);
        KeyBinding now = key("key.autominer.switch", GLFW.GLFW_KEY_L);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.interactionManager == null) {
                enabled = false;
                return;
            }
            while (toggle.wasPressed()) {
                enabled = !enabled;
                state = State.MINING;
                timer = 0;
                release(client);
                say(client, enabled ? "АвтоКопка ВКЛ" : "АвтоКопка ВЫКЛ");
            }
            while (now.wasPressed()) {
                if (enabled) timer = INTERVAL;
            }
            if (enabled) tick(client);
        });
    }

    private void tick(MinecraftClient client) {
        timer++;
        switch (state) {
            case MINING -> {
                if (client.currentScreen != null) return;
                if (timer >= INTERVAL) {
                    release(client);
                    client.options.sneakKey.setPressed(true);
                    state = State.SNEAK;
                    wait = 10;
                    attempts = 0;
                } else {
                    client.options.attackKey.setPressed(true);
                }
            }
            case SNEAK -> {
                client.options.sneakKey.setPressed(true);
                wait--;
                // настоящее "нажатие" ПКМ: игра сама обработает клик, как от мыши
                if (wait <= 0) client.options.useKey.setPressed(true);
                if (wait <= -3) {
                    client.options.useKey.setPressed(false);
                    state = State.WAIT_MENU;
                    wait = 100; // ждём меню до 5 секунд
                }
            }
            case WAIT_MENU -> {
                client.options.sneakKey.setPressed(false);
                wait--;
                // небольшая пауза, чтобы предметы в меню успели прийти с сервера
                if (wait < 85 && client.currentScreen instanceof HandledScreen<?> screen && clickPhase(client, screen)) {
                    say(client, "Фаза выбрана");
                    resume();
                } else if (client.currentScreen == null && wait < 60 && attempts < 2) {
                    attempts++;
                    state = State.SNEAK;
                    wait = 10;
                } else if (wait <= 0) {
                    say(client, client.currentScreen == null ? "Меню не открылось, копаю дальше"
                            : "Фаза не найдена, копаю дальше");
                    resume();
                }
            }
            case RESUME -> {
                if (--wait > 0) return;
                if (client.currentScreen instanceof HandledScreen<?>) client.player.closeHandledScreen();
                state = State.MINING;
            }
        }
    }

    private boolean clickPhase(MinecraftClient client, HandledScreen<?> screen) {
        for (Slot slot : screen.getScreenHandler().slots) {
            if (slot.inventory == client.player.getInventory() || !slot.hasStack()) continue;
            String name = slot.getStack().getName().getString().toLowerCase();
            boolean match = true;
            for (String word : PHASE_WORDS) match &= name.contains(word);
            if (match) {
                client.interactionManager.clickSlot(screen.getScreenHandler().syncId, slot.id, 0,
                        SlotActionType.PICKUP, client.player);
                return true;
            }
        }
        return false;
    }

    private void resume() {
        timer = 0;
        wait = 20;
        state = State.RESUME;
    }

    private static void release(MinecraftClient client) {
        client.options.attackKey.setPressed(false);
        client.options.sneakKey.setPressed(false);
        client.options.useKey.setPressed(false);
    }

    private static void say(MinecraftClient client, String message) {
        client.player.sendMessage(Text.literal(message), true);
    }

    private static KeyBinding key(String id, int code) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyBinding(id, InputUtil.Type.KEYSYM, code, KeyBinding.Category.MISC));
    }
}
