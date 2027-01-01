package octo.game.text;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import studios.milkdromeda.octo.transform.bridge.Instead;

import java.net.URI;

/** What text does when it is clicked or pointed at, which was one class of a kind and a value. */
public final class ChatEvents {
    private ChatEvents() {
    }

    @Instead("net/minecraft/network/chat/ClickEvent.<init>")
    public static ClickEvent click(ClickEvent.Action action, String value) {
        return switch (action) {
            case OPEN_URL -> new ClickEvent.OpenUrl(URI.create(value));
            case OPEN_FILE -> new ClickEvent.OpenFile(value);
            case RUN_COMMAND -> new ClickEvent.RunCommand(value);
            case CHANGE_PAGE -> new ClickEvent.ChangePage(Integer.parseInt(value));
            case COPY_TO_CLIPBOARD -> new ClickEvent.CopyToClipboard(value);
            default -> new ClickEvent.SuggestCommand(value);
        };
    }

    @Instead("net/minecraft/network/chat/ClickEvent.getAction")
    public static ClickEvent.Action action(ClickEvent event) {
        return event.action();
    }

    @Instead("net/minecraft/network/chat/ClickEvent.getValue")
    public static String value(ClickEvent event) {
        return switch (event) {
            case ClickEvent.OpenUrl url -> url.uri().toString();
            case ClickEvent.OpenFile file -> file.path();
            case ClickEvent.RunCommand run -> run.command();
            case ClickEvent.SuggestCommand suggest -> suggest.command();
            case ClickEvent.ChangePage page -> Integer.toString(page.page());
            case ClickEvent.CopyToClipboard copy -> copy.value();
            default -> "";
        };
    }

    @Instead("net/minecraft/network/chat/HoverEvent.<init>")
    public static HoverEvent hover(HoverEvent.Action action, Object value) {
        return switch (value) {
            case ItemStackTemplate item -> new HoverEvent.ShowItem(item);
            case ItemStack stack when !stack.isEmpty() -> new HoverEvent.ShowItem(ItemStackTemplate.fromStack(stack));
            case HoverEvent.EntityTooltipInfo entity -> new HoverEvent.ShowEntity(entity);
            case Component text -> new HoverEvent.ShowText(text);
            case null, default -> new HoverEvent.ShowText(Component.empty());
        };
    }

    @Instead("net/minecraft/network/chat/HoverEvent.getAction")
    public static HoverEvent.Action action(HoverEvent event) {
        return event.action();
    }

    @Instead("net/minecraft/network/chat/HoverEvent.getValue")
    public static Object value(HoverEvent event, HoverEvent.Action action) {
        if (event.action() != action) {
            return null;
        }

        return switch (event) {
            case HoverEvent.ShowItem item -> item.item();
            case HoverEvent.ShowEntity entity -> entity.entity();
            case HoverEvent.ShowText text -> text.value();
            default -> null;
        };
    }
}
