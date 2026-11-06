package forge.deck.io;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.util.FileSection;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads a portable draft group without extracting any files from the archive. */
public final class DraftPodImporter {
    private static final String PREFIX = "draft-pod/";
    private static final int MAX_ARCHIVE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_DECK_BYTES = 256 * 1024;
    private static final int MAX_CARDS_PER_DECK = 4096;

    private DraftPodImporter() {
    }

    public static DeckGroup read(final Path path) throws IOException {
        if (Files.size(path) > MAX_ARCHIVE_BYTES) {
            throw new IOException("The ZIP exceeds the 16 MB import limit.");
        }
        try (ZipFile zip = new ZipFile(path.toFile())) {
            final Map<String, ZipEntry> entries = new HashMap<>();
            final var archiveEntries = zip.entries();
            while (archiveEntries.hasMoreElements()) {
                final ZipEntry entry = archiveEntries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith(PREFIX)) {
                    continue;
                }
                final String name = entry.getName().substring(PREFIX.length());
                if (entries.putIfAbsent(name, entry) != null) {
                    throw new IOException("Duplicate entry: " + name);
                }
                if (entries.size() > DeckGroupSerializer.MAX_DRAFT_PLAYERS) {
                    throw new IOException("A draft pod can contain at most eight decks.");
                }
            }
            if (!entries.containsKey("human.dck") || entries.size() < 2) {
                throw new IOException("Expected draft-pod/human.dck and one to seven AI decks.");
            }

            final Deck human = readDeck(zip, entries.get("human.dck"));
            final DeckGroup pod = new DeckGroup(human.getName());
            pod.setHumanDeck(human);
            for (int seat = 1; seat < entries.size(); seat++) {
                final String name = "ai-" + seat + ".dck";
                final ZipEntry entry = entries.get(name);
                if (entry == null) {
                    throw new IOException("Missing draft-pod/" + name);
                }
                pod.addAiDeck(readDeck(zip, entry));
            }
            return pod;
        }
    }

    private static Deck readDeck(final ZipFile zip, final ZipEntry entry) throws IOException {
        try (var input = zip.getInputStream(entry)) {
            final byte[] bytes = input.readNBytes(MAX_DECK_BYTES + 1);
            if (bytes.length > MAX_DECK_BYTES) {
                throw new IOException("Deck exceeds the 256 KB import limit: " + entry.getName());
            }
            final String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            final Map<String, List<String>> sections = FileSection.parseSections(
                    (text.startsWith("\uFEFF") ? text.substring(1) : text).lines().toList());
            // The deck reader expects the metadata key in lower case. Card sections are case-insensitive.
            final List<String> metadata = sections.entrySet().stream()
                    .filter(section -> section.getKey().equalsIgnoreCase("metadata"))
                    .map(Map.Entry::getValue).findFirst().orElse(List.of());
            sections.put("metadata", metadata);
            final long requestedCards = sections.entrySet().stream()
                    .filter(section -> DeckSection.smartValueOf(section.getKey()) != null)
                    .flatMap(section -> CardPool.processCardList(section.getValue()).stream())
                    .mapToLong(card -> card.getRight()).sum();
            if (requestedCards > MAX_CARDS_PER_DECK) {
                throw new IOException("Too many cards in " + entry.getName());
            }
            final Deck deck = DeckSerializer.fromSections(sections);
            if (deck == null || deck.getName() == null || deck.getName().isBlank() || deck.getMain().isEmpty()) {
                throw new IOException("Missing deck name or main deck: " + entry.getName());
            }
            long loadedCards = 0;
            for (final Map.Entry<DeckSection, CardPool> section : deck) {
                loadedCards += section.getValue().countAll();
                for (final var card : section.getValue()) {
                    if (card.getKey().getRules().isUnsupported()) {
                        throw new IOException("Unsupported card in " + entry.getName() + ": " + card.getKey().getName());
                    }
                }
            }
            if (loadedCards != requestedCards) {
                throw new IOException("Forge could not load all cards in " + entry.getName());
            }
            return deck;
        } catch (final RuntimeException error) {
            throw new IOException("Could not read " + entry.getName(), error);
        }
    }
}
