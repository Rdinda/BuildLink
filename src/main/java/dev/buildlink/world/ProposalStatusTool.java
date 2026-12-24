package dev.buildlink.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.buildlink.edit.Proposal;
import dev.buildlink.edit.Proposals;
import dev.buildlink.mcp.McpTool;
import java.util.Locale;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;

public final class ProposalStatusTool implements McpTool {
    private final MinecraftServer server;
    private final Proposals proposals;

    public ProposalStatusTool(MinecraftServer server, Proposals proposals) {
        this.server = server;
        this.proposals = proposals;
    }

    @Override
    public String name() {
        return "proposal_status";
    }

    @Override
    public String description() {
        return "Informa a situação de uma proposta: pending (esperando o jogador), applied (no mundo), rejected "
                + "(recusada), superseded (trocada por outra) ou undone (aplicada e desfeita). O jogador pode mover, girar e "
                + "mudar o tamanho: min e size, quando presentes, dizem onde a construção ficou.";
    }

    @Override
    public JsonObject inputSchema() {
        return JsonParser.parseString("""
                {"type": "object", "additionalProperties": false, "required": ["id"],
                 "properties": {"id": {"type": "integer"}}}""").getAsJsonObject();
    }

    @Override
    public JsonElement call(JsonObject arguments) throws Exception {
        if (!(arguments.get("id") instanceof JsonPrimitive value && value.isNumber())) {
            throw new IllegalArgumentException("id deve ser um número inteiro");
        }
        int id = value.getAsInt();
        return ServerThread.call(server, () -> {
            JsonObject json = new JsonObject();
            json.addProperty("id", id);
            json.addProperty("state", proposals.state(id)
                    .orElseThrow(() -> new IllegalArgumentException("Não há proposta " + id + " no histórico deste mundo"))
                    .name().toLowerCase(Locale.ROOT));
            proposals.pending().filter(proposal -> proposal.id() == id).ifPresent(proposal -> {
                json.add("min", describe(proposal.layout().min()));
                json.add("size", describe(proposal.layout().size()));
            });
            proposals.history().stream()
                    .filter(entry -> entry.id() == id && entry.state() == Proposal.State.APPLIED).forEach(entry -> {
                        json.add("min", describe(entry.min()));
                        json.add("size", describe(entry.size()));
                    });
            return json;
        });
    }

    private static JsonObject describe(Vec3i vector) {
        JsonObject json = new JsonObject();
        json.addProperty("x", vector.getX());
        json.addProperty("y", vector.getY());
        json.addProperty("z", vector.getZ());
        return json;
    }
}
