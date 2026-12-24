package dev.buildlink.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.buildlink.edit.EditParser;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import dev.buildlink.mcp.McpTool;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;

public final class ProposeEditTool implements McpTool {
    private static final String SCHEMA = """
            {"type": "object", "additionalProperties": false, "required": ["title", "operations"], "properties": {
              "title": {"type": "string", "maxLength": 60, "description": "Short name for the build, shown to the player, in the player's language."},
              "dimension": {"type": "string", "description": "Default: the player's dimension."},
              "operations": {"type": "array", "minItems": 1, "description": "Applied in order; later ones win.", "items": {
                "type": "object", "required": ["op"], "properties": {
                  "op": {"type": "string", "enum": ["fill", "set", "layers"]},
                  "block": {"type": "string", "description": "fill and set. ID with states, for example minecraft:oak_stairs[facing=east]. Use minecraft:air to remove."},
                  "from": {"type": "array", "items": {"type": "integer"}, "minItems": 3, "maxItems": 3, "description": "fill: corner [x, y, z]."},
                  "to": {"type": "array", "items": {"type": "integer"}, "minItems": 3, "maxItems": 3, "description": "fill: opposite corner, inclusive."},
                  "mode": {"type": "string", "enum": ["solid", "walls", "shell"], "description": "fill: everything, only the four walls, or walls with floor and ceiling. Default: solid."},
                  "positions": {"type": "array", "items": {"type": "array", "items": {"type": "integer"}, "minItems": 3, "maxItems": 3}, "description": "set: list of [x, y, z]."},
                  "min": {"type": "object", "properties": {"x": {"type": "integer"}, "z": {"type": "integer"}}, "required": ["x", "z"], "description": "layers: northwest corner."},
                  "legend": {"type": "object", "additionalProperties": {"type": "string"}, "description": "layers: one character per block."},
                  "layers": {"type": "array", "items": {"type": "object", "required": ["y_from", "rows"], "properties": {
                    "y_from": {"type": "integer"}, "y_to": {"type": "integer"}, "rows": {"type": "array", "items": {"type": "string"}}}},
                    "description": "layers: same as in read_region. \\".\\" is air and a space keeps the current block."}
                }}}
            }}""";

    private final MinecraftServer server;
    private final Proposals proposals;

    public ProposeEditTool(MinecraftServer server, Proposals proposals) {
        this.server = server;
        this.proposals = proposals;
    }

    @Override
    public String name() {
        return "propose_edit";
    }

    @Override
    public String description() {
        return "Proposes a build or a change of up to " + EditParser.MAX_BLOCKS + " blocks. It does not change the "
                + "world: the player sees a preview and decides whether to approve it. A new proposal replaces the "
                + "pending one. Use read_region first to learn the terrain. Doors, beds and tall plants need both "
                + "halves. Fences, stairs and glass panes connect on their own.";
    }

    @Override
    public JsonObject inputSchema() {
        return JsonParser.parseString(SCHEMA).getAsJsonObject();
    }

    @Override
    public boolean readOnly() {
        return false;
    }

    @Override
    public JsonElement call(JsonObject arguments) throws Exception {
        String title = arguments.get("title") instanceof JsonPrimitive value ? value.getAsString().strip() : "";
        if (title.isEmpty() || title.length() > Proposal.MAX_TITLE) {
            throw new IllegalArgumentException("title must have 1 to " + Proposal.MAX_TITLE + " characters");
        }
        if (!(arguments.get("operations") instanceof JsonArray operations)) {
            throw new IllegalArgumentException("operations must be a list");
        }
        String dimension = arguments.get("dimension") instanceof JsonPrimitive value ? value.getAsString() : null;
        var changes = EditParser.parse(operations, server.registryAccess().lookupOrThrow(Registries.BLOCK));
        return ServerThread.call(server, () -> {
            Proposal proposal = proposals.propose(title, Players.level(server, dimension), changes);
            JsonObject json = new JsonObject();
            json.addProperty("id", proposal.id());
            json.addProperty("state", "pending");
            json.addProperty("placed", proposal.placed());
            json.addProperty("replaced", proposal.replaced());
            json.addProperty("removed", proposal.removed());
            json.addProperty("containers_affected", proposal.containers());
            json.addProperty("next", "Tell the player that the preview is ready and wait for their decision. "
                    + "Check proposal_status once they say they have decided.");
            return json;
        });
    }
}
