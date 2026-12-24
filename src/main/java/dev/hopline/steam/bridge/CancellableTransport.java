package dev.hopline.steam.bridge;

import dev.hopline.api.transport.HoplineTransport;
import dev.hopline.api.transport.RouteTunnel;
import java.util.function.BooleanSupplier;
import kotlin.jvm.functions.Function0;

/**
 * The only place where a Kotlin type crosses between Hopline and this add-on. On Forge before 1.20.1 both jars carry
 * their own relocated Kotlin, so this class alone is built against Hopline's copy (see build.gradle.kts).
 */
public abstract class CancellableTransport implements HoplineTransport {
    @Override
    public final RouteTunnel connect(String addr, long timeoutMs, Function0<Boolean> isCancelled) {
        return open(addr, timeoutMs, isCancelled::invoke);
    }

    protected abstract RouteTunnel open(String addr, long timeoutMs, BooleanSupplier isCancelled);
}
