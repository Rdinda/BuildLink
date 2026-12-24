package dev.buildlink.http;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** O corpo de uma resposta. */
public record Reply(String type, byte[] body) {
    private static final int ALIGNMENT = 4;

    public static Reply json(Object json) {
        return new Reply("application/json", json.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** O tamanho do JSON em 32 bits, o JSON e os dados. Espaços completam o JSON, para os dados começarem alinhados. */
    public static Reply binary(Object json, byte[] data) {
        byte[] header = json.toString().getBytes(StandardCharsets.UTF_8);
        int size = Math.ceilDiv(header.length, ALIGNMENT) * ALIGNMENT;
        ByteBuffer body = ByteBuffer.allocate(Integer.BYTES + size + data.length).order(ByteOrder.LITTLE_ENDIAN);
        body.putInt(size).put(header).put(" ".repeat(size - header.length).getBytes(StandardCharsets.UTF_8)).put(data);
        return new Reply("application/octet-stream", body.array());
    }
}
