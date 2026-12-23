package atwcrash.stop;

/** Writes where no memory is: Windows ends Java, which leaves only its hs_err_pid file. */
public final class Stop implements net.fabricmc.api.ClientModInitializer {
    @Override public void onInitializeClient() {
        try {
            Class<?> type = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field field = type.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            type.getMethod("putAddress", long.class, long.class).invoke(field.get(null), 0L, 0L);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
