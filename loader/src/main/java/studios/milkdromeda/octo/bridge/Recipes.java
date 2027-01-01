package studios.milkdromeda.octo.bridge;

import studios.milkdromeda.octo.util.Failures;
import studios.milkdromeda.octo.util.OctoLog;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the game asks of every recipe as it loads them, asked of one a mod
 * from another version made without the load resting on the answer.
 *
 * <p>The game sorts recipes by type and lists what each shows in the recipe
 * book, all in one go, and ended the server at the first that could not say.
 */
public final class Recipes {
    private static final OctoLog LOG = OctoLog.of(Recipes.class);
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private Recipes() {
    }

    /** {@code builder.put(recipe.getType(), recipe)}. */
    public static Object sort(Object builder, Object type, Object recipe) throws Throwable {
        if (type == null) {
            report(recipe, "has no type, so it is left out");
            return builder;
        }

        return invoke(builder.getClass().getMethod("put", Object.class, Object.class), builder, type, recipe);
    }

    /** {@code recipe.display()}. */
    public static List<?> display(Object recipe) {
        try {
            List<?> shown = (List<?>) invoke(recipe.getClass().getMethod("display"), recipe);
            return shown == null ? List.of() : shown;
        } catch (Throwable e) {
            Failures.rethrowIfFatal(e);

            if (report(recipe, "works, but is not in the recipe book: " + Failures.describe(e))) {
                OctoLog.detail(e);
            }

            return List.of();
        }
    }

    private static boolean report(Object recipe, String what) {
        boolean first = REPORTED.add(recipe.getClass().getName() + what);

        if (first) {
            LOG.warn("a recipe of {} {}", recipe.getClass().getName(), what);
        }

        return first;
    }

    private static Object invoke(Method method, Object on, Object... arguments) throws Throwable {
        method.setAccessible(true);

        try {
            return method.invoke(on, arguments);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
