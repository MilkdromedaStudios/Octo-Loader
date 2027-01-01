package net.minecraftforge.eventbus.api;

import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Base class for everything posted on a Forge event bus. */
public abstract class Event {
    /**
     * Whether an event's class, or one it extends, is marked. Forge writes the
     * answers into each event class as it loads it; here the marks are read.
     */
    private static final ClassValue<Boolean> CANCELABLE = marked(Cancelable.class);
    private static final ClassValue<Boolean> HAS_RESULT = marked(HasResult.class);

    private boolean canceled;
    private Result result = Result.DEFAULT;
    private EventPriority phase;

    public enum Result { DENY, DEFAULT, ALLOW }

    /** Marks an event whose listeners decide something other than whether it happens. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    public @interface HasResult {
    }

    private static ClassValue<Boolean> marked(Class<? extends Annotation> mark) {
        return new ClassValue<>() {
            @Override
            protected Boolean computeValue(Class<?> type) {
                for (Class<?> at = type; at != null && at != Event.class; at = at.getSuperclass()) {
                    if (at.isAnnotationPresent(mark)) {
                        return true;
                    }
                }

                return false;
            }
        };
    }

    public boolean isCancelable() {
        return CANCELABLE.get(getClass());
    }

    public boolean isCanceled() {
        return canceled;
    }

    public void setCanceled(boolean cancel) {
        if (!isCancelable()) {
            throw new UnsupportedOperationException(getClass().getName() + " is not cancelable");
        }

        this.canceled = cancel;
    }

    public boolean hasResult() {
        return HAS_RESULT.get(getClass());
    }

    public Result getResult() {
        return result;
    }

    public void setResult(Result value) {
        this.result = value;
    }

    /** The priority of the listeners being told now. */
    public EventPriority getPhase() {
        return phase;
    }

    public void setPhase(EventPriority value) {
        this.phase = value;
    }
}
