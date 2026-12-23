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
    private static final int MAX_TITLE = 60;
    private static final String SCHEMA = """
            {"type": "object", "additionalProperties": false, "required": ["title", "operations"], "properties": {
              "title": {"type": "string", "maxLength": 60, "description": "Nome curto da construção, mostrado ao jogador."},
              "dimension": {"type": "string", "description": "Padrão: a dimensão do jogador."},
              "operations": {"type": "array", "minItems": 1, "description": "Aplicadas em ordem; as posteriores prevalecem.", "items": {
                "type": "object", "required": ["op"], "properties": {
                  "op": {"type": "string", "enum": ["fill", "set", "layers"]},
                  "block": {"type": "string", "description": "fill e set. ID com estados, por exemplo minecraft:oak_stairs[facing=east]. Use minecraft:air para remover."},
                  "from": {"type": "array", "items": {"type": "integer"}, "minItems": 3, "maxItems": 3, "description": "fill: canto [x, y, z]."},
                  "to": {"type": "array", "items": {"type": "integer"}, "minItems": 3, "maxItems": 3, "description": "fill: canto oposto, inclusivo."},
                  "mode": {"type": "string", "enum": ["solid", "walls", "shell"], "description": "fill: tudo, só as quatro paredes, ou paredes com piso e teto. Padrão: solid."},
                  "positions": {"type": "array", "items": {"type": "array", "items": {"type": "integer"}, "minItems": 3, "maxItems": 3}, "description": "set: lista de [x, y, z]."},
                  "min": {"type": "object", "properties": {"x": {"type": "integer"}, "z": {"type": "integer"}}, "required": ["x", "z"], "description": "layers: canto noroeste."},
                  "legend": {"type": "object", "additionalProperties": {"type": "string"}, "description": "layers: um caractere para cada bloco."},
                  "layers": {"type": "array", "items": {"type": "object", "required": ["y_from", "rows"], "properties": {
                    "y_from": {"type": "integer"}, "y_to": {"type": "integer"}, "rows": {"type": "array", "items": {"type": "string"}}}},
                    "description": "layers: como em read_region. \\".\\" é ar e espaço mantém o bloco atual."}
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
        return "Propõe uma construção ou mudança, de até " + EditParser.MAX_BLOCKS + " blocos. Não altera o mundo: o "
                + "jogador vê a prévia e decide se aprova. Uma proposta nova substitui a pendente. Antes, use "
                + "read_region para conhecer o terreno. Portas, camas e plantas altas precisam das duas metades. "
                + "Cercas, escadas e vidraças se conectam sozinhas.";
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
        if (title.isEmpty() || title.length() > MAX_TITLE) {
            throw new IllegalArgumentException("title deve ter de 1 a " + MAX_TITLE + " caracteres");
        }
        if (!(arguments.get("operations") instanceof JsonArray operations)) {
            throw new IllegalArgumentException("operations deve ser uma lista");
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
            json.addProperty("next", "Avise o jogador que a prévia está pronta e espere a decisão dele. "
                    + "Consulte proposal_status quando ele disser que decidiu.");
            return json;
        });
    }
}
