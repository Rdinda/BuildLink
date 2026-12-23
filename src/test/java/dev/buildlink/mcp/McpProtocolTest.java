package dev.buildlink.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class McpProtocolTest {
    private final McpProtocol protocol = new McpProtocol("0.1.0", "instruções", List.of(new FakeTool()));

    @ParameterizedTest
    @CsvSource({"2025-06-18,2025-06-18", "2025-11-25,2025-11-25", "2099-01-01,2025-11-25"})
    void negotiatesTheVersion(String requested, String expected) {
        JsonObject result = request("initialize", "{\"protocolVersion\":\"" + requested + "\"}").getAsJsonObject("result");
        assertEquals(expected, result.get("protocolVersion").getAsString());
        assertTrue(result.getAsJsonObject("capabilities").has("tools"));
        assertEquals("buildlink", result.getAsJsonObject("serverInfo").get("name").getAsString());
    }

    @Test
    void listsAndCallsTools() {
        JsonObject tool = request("tools/list", "{}").getAsJsonObject("result").getAsJsonArray("tools").get(0).getAsJsonObject();
        assertEquals("echo", tool.get("name").getAsString());

        JsonObject result = request("tools/call", "{\"name\":\"echo\",\"arguments\":{\"a\":1}}").getAsJsonObject("result");
        assertFalse(result.get("isError").getAsBoolean());
        assertEquals("{\"a\":1}", text(result));
    }

    @Test
    void reportsToolFailuresToTheModel() {
        JsonObject result = request("tools/call", "{\"name\":\"echo\",\"arguments\":{\"fail\":true}}").getAsJsonObject("result");
        assertTrue(result.get("isError").getAsBoolean());
        assertEquals("falhou de propósito", text(result));
    }

    @Test
    void reportsProtocolErrors() {
        assertEquals(-32601, errorCode(request("nada", "{}")));
        assertEquals(-32602, errorCode(request("tools/call", "{\"name\":\"nada\"}")));
        assertEquals(-32602, errorCode(request("tools/call", "[]")));
        assertEquals(-32602, errorCode(request("tools/call", "{\"name\":\"echo\",\"arguments\":3}")));
        assertEquals(-32700, errorCode(send("{")));
        assertEquals(-32600, errorCode(send("[]")));
        assertEquals(-32600, errorCode(send("")));
        assertEquals(-32600, errorCode(send("{\"id\":1,\"method\":\"ping\"}")));
        assertEquals(-32600, errorCode(send("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":{}}")));
    }

    @Test
    void doesNotAnswerNotificationsOrResponses() {
        assertTrue(protocol.handle("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}").isEmpty());
        assertTrue(protocol.handle("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}").isEmpty());
    }

    private JsonObject request(String method, String params) {
        JsonObject response = send("{\"jsonrpc\":\"2.0\",\"id\":\"x\",\"method\":\"" + method + "\",\"params\":" + params + "}");
        assertEquals("x", response.get("id").getAsString());
        return response;
    }

    private JsonObject send(String body) {
        return JsonParser.parseString(protocol.handle(body).orElseThrow()).getAsJsonObject();
    }

    private static int errorCode(JsonObject response) {
        return response.getAsJsonObject("error").get("code").getAsInt();
    }

    private static String text(JsonObject result) {
        return result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
    }
}
