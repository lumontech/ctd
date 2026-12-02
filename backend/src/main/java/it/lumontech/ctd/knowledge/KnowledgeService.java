package it.lumontech.ctd.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import it.lumontech.ctd.ai.AiService;
import it.lumontech.ctd.common.BusinessException;
import it.lumontech.ctd.common.NotFoundException;
import it.lumontech.ctd.knowledge.KnowledgeDtos.*;
import it.lumontech.ctd.tenant.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Base di conoscenza aziendale: note collegate, vista a grafo e risposte alle domande. */
@Service
public class KnowledgeService {

    private static final Pattern LINK = Pattern.compile("\\[\\[([^\\]|#]+)(?:[|#][^\\]]*)?]]");
    private static final Set<String> STOP = Set.of("il", "lo", "la", "i", "gli", "le", "un", "una", "uno", "di", "da", "in",
            "con", "su", "per", "tra", "fra", "e", "o", "a", "che", "chi", "cosa", "come", "quale", "quali", "quando", "dove",
            "del", "della", "dei", "delle", "al", "alla", "ai", "alle", "nel", "nella", "è", "sono", "ha", "hanno", "mi", "ci",
            "si", "non", "piu", "più", "quanto", "quanti", "dell", "l", "d", "ctd");

    private final KnowledgeNoteRepository notes;
    private final ApplicationEventPublisher publisher;
    private final AiService ai;
    private final ObjectMapper json;

    public KnowledgeService(KnowledgeNoteRepository notes, ApplicationEventPublisher publisher, AiService ai, ObjectMapper json) {
        this.notes = notes;
        this.publisher = publisher;
        this.ai = ai;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<NoteSummary> list() {
        return notes.findAllByOrderByTitleAsc().stream()
                .map(n -> new NoteSummary(n.getId(), n.getTitle(), n.getTags(), excerpt(n.getContent(), 180), n.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public NoteView get(UUID id) {
        KnowledgeNote n = load(id);
        List<KnowledgeNote> all = notes.findAllByOrderByTitleAsc();
        Map<String, KnowledgeNote> byTitle = index(all);
        List<LinkRef> links = links(n.getContent()).stream()
                .map(t -> Optional.ofNullable(byTitle.get(key(t))).map(x -> new LinkRef(x.getId(), x.getTitle())).orElse(new LinkRef(null, t)))
                .toList();
        List<LinkRef> backlinks = all.stream()
                .filter(o -> !o.getId().equals(n.getId()))
                .filter(o -> links(o.getContent()).stream().anyMatch(t -> key(t).equals(key(n.getTitle()))))
                .map(o -> new LinkRef(o.getId(), o.getTitle()))
                .toList();
        return new NoteView(n.getId(), n.getTitle(), n.getContent(), n.getTags(), n.getSources(), links, backlinks,
                n.getCreatedBy(), n.getCreatedAt(), n.getUpdatedAt());
    }

    @Transactional
    public NoteView create(NoteInput in, String author) {
        if (notes.existsByTitleIgnoreCase(in.title().trim())) throw new BusinessException("Esiste già una nota con questo titolo");
        KnowledgeNote n = notes.save(new KnowledgeNote(in.title().trim(), in.content(), clean(in.tags()), in.sources(), author));
        changed(n.getId(), false);
        return get(n.getId());
    }

    @Transactional
    public NoteView update(UUID id, NoteInput in) {
        KnowledgeNote n = load(id);
        String title = in.title().trim();
        if (!title.equalsIgnoreCase(n.getTitle()) && notes.existsByTitleIgnoreCase(title)) {
            throw new BusinessException("Esiste già una nota con questo titolo");
        }
        n.setTitle(title);
        n.setContent(in.content());
        n.setTags(clean(in.tags()));
        n.setSources(in.sources());
        changed(id, false);
        return get(id);
    }

    @Transactional
    public void delete(UUID id) {
        notes.delete(load(id));
        changed(id, true);
    }

    @Transactional(readOnly = true)
    public Graph graph() {
        List<KnowledgeNote> all = notes.findAllByOrderByTitleAsc();
        Map<String, KnowledgeNote> byTitle = index(all);
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        List<GraphLink> links = new ArrayList<>();
        Map<String, Integer> degree = new HashMap<>();
        for (KnowledgeNote n : all) {
            String src = key(n.getTitle());
            for (String target : links(n.getContent())) {
                String dst = key(target);
                if (dst.equals(src)) continue;
                String pair = src.compareTo(dst) < 0 ? src + "|" + dst : dst + "|" + src;
                if (!seen.add(pair)) continue;
                links.add(new GraphLink(src, dst));
                degree.merge(src, 1, Integer::sum);
                degree.merge(dst, 1, Integer::sum);
                if (!byTitle.containsKey(dst)) {
                    nodes.putIfAbsent(dst, new GraphNode(dst, null, target.trim(), List.of(), 0, true));
                }
            }
        }
        List<GraphNode> result = new ArrayList<>();
        for (KnowledgeNote n : all) {
            String k = key(n.getTitle());
            result.add(new GraphNode(k, n.getId(), n.getTitle(), n.getTags(), degree.getOrDefault(k, 0), false));
        }
        nodes.values().forEach(g -> result.add(new GraphNode(g.key(), null, g.title(), List.of(), degree.getOrDefault(g.key(), 0), true)));
        return new Graph(result, links);
    }

    /** Risponde a una domanda: con l'AI attiva usa RAG su pgvector, altrimenti una ricerca testuale sulle note. */
    @Transactional(readOnly = true)
    public Answer ask(String question) {
        List<KnowledgeNote> all = notes.findAllByOrderByTitleAsc();
        if (all.isEmpty()) {
            return new Answer("La base di conoscenza è ancora vuota. Aggiungi qualche nota e chiedimi di nuovo.", List.of(), "empty");
        }
        if (ai.chatAvailable()) {
            List<KnowledgeNote> context = new ArrayList<>();
            if (ai.vectorAvailable()) {
                Map<UUID, KnowledgeNote> byId = all.stream().collect(Collectors.toMap(KnowledgeNote::getId, n -> n));
                ai.similar(question, "note", 6).forEach(id -> Optional.ofNullable(byId.get(id)).ifPresent(context::add));
            }
            if (context.isEmpty()) context.addAll(rank(all, question, 6));
            String ctx = context.stream()
                    .map(n -> "### " + n.getTitle() + "\n" + n.getContent())
                    .collect(Collectors.joining("\n\n"));
            String answer = ai.chat("""
                    Sei l'assistente della base di conoscenza aziendale. Rispondi in italiano, in modo breve e parlato
                    (la risposta viene letta ad alta voce), usando SOLO le note fornite. Se l'informazione non c'è,
                    dillo chiaramente. Non usare markdown, elenchi o link.""",
                    "Note:\n" + ctx + "\n\nDomanda: " + question);
            return new Answer(answer, refs(context), "ai");
        }
        List<KnowledgeNote> best = rank(all, question, 3);
        if (best.isEmpty()) {
            return new Answer("Non ho trovato nulla di pertinente nelle note. Prova a riformulare la domanda.", List.of(), "search");
        }
        KnowledgeNote top = best.getFirst();
        String text = "Ecco cosa so su " + top.getTitle() + ". " + speakable(top.getContent(), 600);
        return new Answer(text, refs(best), "search");
    }

    /** Importa le note iniziali (ricerca online su CTD Centro Tessile Denim) senza sovrascrivere quelle esistenti. */
    @Transactional
    public SeedResult seed(String author) {
        try (InputStream in = new ClassPathResource("knowledge/ctd-seed.json").getInputStream()) {
            JsonNode root = json.readTree(in);
            int created = 0, skipped = 0;
            for (JsonNode n : root.path("notes")) {
                String title = n.path("title").asText();
                if (notes.existsByTitleIgnoreCase(title)) {
                    skipped++;
                    continue;
                }
                List<String> tags = new ArrayList<>();
                n.path("tags").forEach(t -> tags.add(t.asText()));
                List<String> sources = new ArrayList<>();
                n.path("sources").forEach(t -> sources.add(t.asText()));
                KnowledgeNote note = notes.save(new KnowledgeNote(title, n.path("content").asText(), tags, sources, author));
                changed(note.getId(), false);
                created++;
            }
            return new SeedResult(created, skipped);
        } catch (Exception e) {
            throw new BusinessException("Import note iniziali non riuscito: " + e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public boolean isEmpty() {
        return notes.count() == 0;
    }

    @Transactional(readOnly = true)
    public Optional<KnowledgeNote> find(UUID id) {
        return notes.findById(id);
    }

    // ---------- interni ----------

    private List<KnowledgeNote> rank(List<KnowledgeNote> all, String question, int limit) {
        Set<String> terms = tokens(question);
        if (terms.isEmpty()) return List.of();
        record Scored(KnowledgeNote note, double score) {}
        return all.stream()
                .map(n -> {
                    Set<String> title = tokens(n.getTitle());
                    String body = normalize(n.getContent() + " " + String.join(" ", n.getTags()));
                    double s = 0;
                    for (String t : terms) {
                        if (title.contains(t)) s += 5;
                        int idx = 0, count = 0;
                        while ((idx = body.indexOf(t, idx)) >= 0 && count < 10) { count++; idx += t.length(); }
                        s += count;
                    }
                    return new Scored(n, s);
                })
                .filter(x -> x.score() > 0)
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .limit(limit)
                .map(Scored::note)
                .toList();
    }

    private static Set<String> tokens(String s) {
        Set<String> out = new LinkedHashSet<>();
        for (String t : normalize(s).split("[^a-z0-9]+")) {
            if (t.length() < 2 || STOP.contains(t)) continue;
            out.add(t.length() > 5 ? t.substring(0, t.length() - 1) : t); // stemming minimo singolare/plurale
        }
        return out;
    }

    private static String normalize(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    static List<String> links(String content) {
        List<String> out = new ArrayList<>();
        Matcher m = LINK.matcher(content == null ? "" : content);
        while (m.find()) out.add(m.group(1).trim());
        return out;
    }

    private static Map<String, KnowledgeNote> index(List<KnowledgeNote> all) {
        Map<String, KnowledgeNote> m = new HashMap<>();
        all.forEach(n -> m.put(key(n.getTitle()), n));
        return m;
    }

    private static String key(String title) {
        return normalize(title).trim();
    }

    private static List<LinkRef> refs(List<KnowledgeNote> list) {
        return list.stream().map(n -> new LinkRef(n.getId(), n.getTitle())).toList();
    }

    private static List<String> clean(List<String> tags) {
        if (tags == null) return List.of();
        return tags.stream().map(t -> t.trim().toLowerCase(Locale.ROOT).replace(' ', '-')).filter(t -> !t.isEmpty()).distinct().toList();
    }

    /** Testo leggibile ad alta voce: senza markdown, link e simboli. */
    static String speakable(String md, int max) {
        String s = md.replaceAll("\\[\\[([^\\]|#]+)(?:[|#][^\\]]*)?]]", "$1")
                .replaceAll("\\*\\*|__|[*_`#>]", "")
                .replaceAll("(?m)^\\s*-\\s+", "")
                .replaceAll("\\s*\\n+\\s*", ". ")
                .replaceAll("\\.\\s*\\.", ".")
                .replaceAll("\\s{2,}", " ")
                .trim();
        if (s.length() <= max) return s;
        int cut = s.lastIndexOf(". ", max);
        return s.substring(0, cut > 100 ? cut + 1 : max) + (cut > 100 ? "" : "…");
    }

    private static String excerpt(String md, int max) {
        String s = speakable(md, max);
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    private KnowledgeNote load(UUID id) {
        return notes.findById(id).orElseThrow(() -> new NotFoundException("Nota non trovata"));
    }

    private void changed(UUID id, boolean deleted) {
        TenantContext.current().ifPresent(t -> publisher.publishEvent(new KnowledgeChangedEvent(t, id, deleted)));
    }
}
