package dev.buildlink.http;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.LongSupplier;

/** Códigos de uso único que abrem o visualizador sem expor o token no endereço. */
public final class Tickets {
    static final long LIFETIME_MILLIS = 5 * 60 * 1000;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Long> expirations = new HashMap<>();
    private final LongSupplier clock;

    public Tickets() {
        this(System::currentTimeMillis);
    }

    Tickets(LongSupplier clock) {
        this.clock = clock;
    }

    public synchronized String issue() {
        long now = clock.getAsLong();
        expirations.values().removeIf(expiration -> expiration <= now);
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        String ticket = HexFormat.of().formatHex(bytes);
        expirations.put(ticket, now + LIFETIME_MILLIS);
        return ticket;
    }

    synchronized boolean redeem(String ticket) {
        Long expiration = expirations.remove(ticket);
        return expiration != null && expiration > clock.getAsLong();
    }
}
