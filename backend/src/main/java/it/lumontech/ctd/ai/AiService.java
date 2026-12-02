package it.lumontech.ctd.ai;

import it.lumontech.ctd.common.AppProperties;
import it.lumontech.ctd.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Funzioni AI opzionali (Spring AI): ricerca semantica su pgvector e chat.
 * Si attivano con il profilo {@code ai} e una chiave del modello; senza, l'applicazione funziona lo stesso.
 */
@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    private final VectorStore vectorStore;
    private final ChatClient chatClient;
    private final AppProperties props;

    public AiService(ObjectProvider<VectorStore> vectorStore, ObjectProvider<ChatClient.Builder> chat, AppProperties props) {
        this.vectorStore = vectorStore.getIfAvailable();
        ChatClient.Builder builder = chat.getIfAvailable();
        this.chatClient = builder == null ? null : builder.build();
        this.props = props;
    }

    public boolean vectorAvailable() {
        return vectorStore != null;
    }

    public boolean chatAvailable() {
        return chatClient != null;
    }

    /** Indicizza un documento del tenant corrente; l'id del documento coincide con quello del record. */
    public void index(UUID tenantId, String type, UUID refId, String title, String text) {
        if (vectorStore == null) return;
        try {
            vectorStore.delete(List.of(refId.toString()));
            Map<String, Object> meta = new HashMap<>();
            meta.put("tenantId", tenantId.toString());
            meta.put("type", type);
            meta.put("refId", refId.toString());
            meta.put("title", title);
            vectorStore.add(List.of(new Document(refId.toString(), text, meta)));
        } catch (Exception e) {
            log.warn("Indicizzazione {} {} non riuscita: {}", type, refId, e.getMessage());
        }
    }

    public void remove(UUID refId) {
        if (vectorStore == null) return;
        try {
            vectorStore.delete(List.of(refId.toString()));
        } catch (Exception e) {
            log.warn("Rimozione indice {} non riuscita: {}", refId, e.getMessage());
        }
    }

    public record Hit(UUID refId, String type, String title, double score) {}

    public List<Hit> search(String query, String type, int topK) {
        if (vectorStore == null) return List.of();
        String tenant = TenantContext.require().toString();
        String filter = "tenantId == '" + tenant + "'" + (type == null ? "" : " && type == '" + type.replace("'", "") + "'");
        List<Document> docs = vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(topK > 0 ? topK : props.ai().searchTopK())
                .similarityThreshold(props.ai().similarityThreshold())
                .filterExpression(filter)
                .build());
        if (docs == null) return List.of();
        return docs.stream().map(d -> new Hit(UUID.fromString(String.valueOf(d.getMetadata().get("refId"))),
                String.valueOf(d.getMetadata().get("type")), String.valueOf(d.getMetadata().get("title")),
                d.getScore() == null ? 0 : d.getScore())).toList();
    }

    public List<UUID> similar(String query, String type, int topK) {
        return search(query, type, topK).stream().map(Hit::refId).toList();
    }

    public String chat(String system, String user) {
        if (chatClient == null) throw new IllegalStateException("Modello chat non configurato");
        return chatClient.prompt().system(system).user(user).call().content();
    }
}
