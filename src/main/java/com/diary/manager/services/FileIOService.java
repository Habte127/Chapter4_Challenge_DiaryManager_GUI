package com.diary.manager.services;

import com.diary.manager.exceptions.DiaryException;
import com.diary.manager.exceptions.FileOperationException;
import com.diary.manager.models.DiaryEntry;
import com.diary.manager.models.DiaryManager;
import com.diary.manager.tasks.SaveTask;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import javafx.concurrent.Service;
import javafx.concurrent.Task;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class FileIOService {

    private final Path dataDir;
    private final Path entriesDir;
    private final Path metadataFile;
    private static final String TAGS_PREFIX = "Tags:";
    private static final String MOOD_PREFIX = "Mood:";
    private static final String FAVORITE_PREFIX = "Favorite:";
    private static final DateTimeFormatter FILE_NAME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");
    private static final Gson gson = new GsonBuilder()
            .registerTypeAdapter(LocalDateTime.class, (JsonSerializer<LocalDateTime>) (src, typeOfSrc, context) -> new JsonPrimitive(src.toString()))
            .registerTypeAdapter(LocalDateTime.class, (JsonDeserializer<LocalDateTime>) (json, typeOfT, context) -> LocalDateTime.parse(json.getAsString()))
            .setPrettyPrinting()
            .create();

    public FileIOService() {
        this(Paths.get("data"));
    }

    public FileIOService(Path baseDir) {
        this.dataDir = baseDir;
        this.entriesDir = baseDir.resolve("entries");
        this.metadataFile = baseDir.resolve("metadata.json");
        try {
            createDirectories();
        } catch (FileOperationException e) {
            // Or handle it more gracefully
            throw new RuntimeException(e);
        }
    }

    private void createDirectories() throws FileOperationException {
        try {
            Files.createDirectories(entriesDir);
        } catch (IOException e) {
            throw new FileOperationException("Failed to create data directories", entriesDir, FileOperationException.FileOperation.CREATE, e);
        }
    }

    public void saveEntry(DiaryEntry entry) {
        SaveTask saveTask = new SaveTask(entry);
        new Thread(saveTask).start();

        // Also save metadata
        try {
            saveMetadata();
        } catch (DiaryException e) {
            // Log this error, as it's happening in a background-like thread
            System.err.println("Error saving metadata after async save: " + e.getMessage());
        }
    }

    public void saveEntrySync(DiaryEntry entry) throws DiaryException {
        try {
            String fileName = generateFileName(entry);
            Path filePath = entriesDir.resolve(fileName);

            // Save title, tags, mood, favorite, and content
            String tagsLine = TAGS_PREFIX + String.join(",", entry.getTags());
            String moodLine = MOOD_PREFIX + entry.getMood();
            String favoriteLine = FAVORITE_PREFIX + entry.isFavorite();
            String fileContent = entry.getTitle() + "\n" + tagsLine + "\n" + moodLine + "\n" + favoriteLine + "\n\n" + entry.getContent();
            Files.writeString(filePath, fileContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

        } catch (IOException e) {
            throw new FileOperationException("Failed to save entry: " + entry.getTitle(), entriesDir.resolve(entry.getTitle()), FileOperationException.FileOperation.WRITE, e);
        }
    }

    private String generateFileName(DiaryEntry entry) {
        return entry.getId() + ".txt";
    }

    public List<DiaryEntry> loadAllEntries() throws DiaryException {
        List<DiaryEntry> entries = null;

        if (Files.exists(metadataFile)) {
            try {
                entries = loadFromMetadata();
            } catch (IOException | JsonSyntaxException e) {
                System.err.println("Metadata file is corrupted or unreadable, falling back to directory scan. Error: " + e.getMessage());
                // Fall through to directory scan
            }
        }

        if (entries == null) {
            try {
                entries = scanEntriesDirectory();
                saveMetadata(entries);
            } catch (IOException e) {
                throw new FileOperationException("Failed to load entries from directory", entriesDir, FileOperationException.FileOperation.READ, e);
            }
        }

        return entries;
    }


    private List<DiaryEntry> loadFromMetadata() throws IOException {
        String json = Files.readString(metadataFile);
        Type listType = new TypeToken<List<DiaryEntry>>(){}.getType();
        List<DiaryEntry> entries = gson.fromJson(json, listType);

        // Load content for each entry
        if (entries != null) {
            for (DiaryEntry entry : entries) {
                loadEntryContent(entry);
            }
        } else {
            entries = new ArrayList<>();
        }

        return entries;
    }

    private List<DiaryEntry> scanEntriesDirectory() throws IOException {
        List<DiaryEntry> entries = new ArrayList<>();

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(entriesDir, "*.txt")) {
            for (Path file : stream) {
                try {
                    DiaryEntry entry = loadEntryFromFile(file);
                    entries.add(entry);
                } catch (IOException e) {
                    System.err.println("Failed to load file: " + file.getFileName());
                }
            }
        }

        return entries;
    }

    private DiaryEntry loadEntryFromFile(Path file) throws IOException {
        String fileName = file.getFileName().toString();
        List<String> lines = Files.readAllLines(file);

        DiaryEntry entry = new DiaryEntry();
        entry.setId(fileName.replace(".txt", ""));

        if (lines.size() >= 4) {
            entry.setTitle(lines.get(0));
            String tagsLine = lines.get(1);
            if (tagsLine.startsWith(TAGS_PREFIX)) {
                String[] tags = tagsLine.substring(TAGS_PREFIX.length()).split(",");
                entry.setTags(Arrays.stream(tags).filter(t -> !t.isEmpty()).collect(Collectors.toList()));
            }
            String moodLine = lines.get(2);
            if (moodLine.startsWith(MOOD_PREFIX)) {
                entry.setMood(moodLine.substring(MOOD_PREFIX.length()));
            }
            String favoriteLine = lines.get(3);
            if (favoriteLine.startsWith(FAVORITE_PREFIX)) {
                entry.setFavorite(Boolean.parseBoolean(favoriteLine.substring(FAVORITE_PREFIX.length())));
            }

            if (lines.size() > 5) {
                String content = String.join("\n", lines.subList(5, lines.size()));
                entry.setContent(content);
            }
        } else if (!lines.isEmpty()) {
            entry.setTitle(lines.get(0));
        } else {
            entry.setTitle("Untitled");
        }


        // Try to parse date from file attributes
        try {
            var creationTime = Files.getAttribute(file, "creationTime");
            if (creationTime != null) {
                entry.setCreatedDate(LocalDateTime.ofInstant(((java.nio.file.attribute.FileTime) creationTime).toInstant(), ZoneId.systemDefault()));
            }
            var modifiedTime = Files.getLastModifiedTime(file);
            entry.setModifiedDate(LocalDateTime.ofInstant(modifiedTime.toInstant(), ZoneId.systemDefault()));
        } catch (Exception e) {
            // Use current date if parsing fails
            entry.setCreatedDate(LocalDateTime.now());
            entry.setModifiedDate(LocalDateTime.now());
        }

        return entry;
    }

    private void loadEntryContent(DiaryEntry entry) throws IOException {
        if (entry.getId() == null) return;
        String fileName = entry.getId() + ".txt";
        Path filePath = entriesDir.resolve(fileName);

        if (Files.exists(filePath)) {
            // In metadata-driven load, the content is not in the metadata, so we load it.
            // The title and tags are already in the entry object from metadata.
            // We need to be careful not to overwrite them with file content.
            // The current implementation of loadEntryFromFile parses title/tags from the file,
            // but here we just need the raw content.
            List<String> lines = Files.readAllLines(filePath);
            if (lines.size() > 5) {
                entry.setContent(String.join("\n", lines.subList(5, lines.size())));
            } else {
                entry.setContent("");
            }
        }
    }

    private void saveMetadata() throws DiaryException {
        try {
            List<DiaryEntry> entries = DiaryManager.getInstance().getAllEntries();
            saveMetadata(entries);
        } catch (IOException e) {
            throw new FileOperationException("Failed to save metadata", metadataFile, FileOperationException.FileOperation.WRITE, e);
        }
    }

    private void saveMetadata(List<DiaryEntry> entries) throws IOException {
        String json = gson.toJson(entries);
        Files.writeString(metadataFile, json,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    public void updateEntry(DiaryEntry entry) throws DiaryException {
        saveEntrySync(entry); // Use sync version for direct update
        saveMetadata();
    }

    public void deleteEntry(DiaryEntry entry) throws DiaryException {
        try {
            if (entry.getId() == null) return;
            String fileName = entry.getId() + ".txt";
            Path filePath = entriesDir.resolve(fileName);

            if (Files.exists(filePath)) {
                Files.delete(filePath);
            }

            saveMetadata();

        } catch (IOException e) {
            throw new FileOperationException("Failed to delete entry: " + entry.getTitle(), entriesDir.resolve(entry.getId()), FileOperationException.FileOperation.DELETE, e);
        }
    }

    public Task<Void> createExportTask(List<DiaryEntry> entries, Path exportPath) {
        return new Task<>() {
            @Override
            protected Void call() throws Exception {
                updateMessage("Exporting entries...");

                int total = entries.size();
                for (int i = 0; i < total; i++) {
                    DiaryEntry entry = entries.get(i);
                    String content = "Title: " + entry.getTitle() + "\n"
                            + "Date: " + entry.getFormattedDate() + "\n"
                            + "Tags: " + String.join(", ", entry.getTags()) + "\n"
                            + "Content:\n" + entry.getContent() + "\n"
                            + "---\n\n";

                    Files.writeString(exportPath, content,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);

                    updateProgress(i + 1, total);
                }

                updateMessage("Export completed!");
                return null;
            }
        };
    }

    public Service<Void> createExportService(List<DiaryEntry> entries, Path exportPath) {
        return new Service<>() {
            @Override
            protected Task<Void> createTask() {
                return createExportTask(entries, exportPath);
            }
        };
    }

    public long getTotalStorageUsed() throws IOException {
        try (Stream<Path> walk = Files.walk(dataDir)) {
            return walk
                    .filter(Files::isRegularFile)
                    .mapToLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (IOException e) {
                            return 0L;
                        }
                    })
                    .sum();
        }
    }
}