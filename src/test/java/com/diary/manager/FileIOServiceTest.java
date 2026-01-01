package com.diary.manager;

import com.diary.manager.models.DiaryEntry;
import com.diary.manager.services.FileIOService;
import javafx.concurrent.Task;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class FileIOServiceTest {

    @TempDir
    Path tempDir;

    private FileIOService fileIOService;
    private Path testDataDir;
    private Path testEntriesDir;

    @BeforeEach
    void setUp() throws Exception {
        // Create test directories
        testDataDir = tempDir.resolve("data");
        testEntriesDir = testDataDir.resolve("entries");
        Files.createDirectories(testEntriesDir);

        // Initialize FileIOService with test directory
        fileIOService = new FileIOService(testDataDir);
    }

    @Test
    void testCreateDirectories() {
        // Verify directories were created
        assertTrue(Files.exists(testDataDir));
        assertTrue(Files.exists(testEntriesDir));
    }

    @Test
    void testSaveAndLoadEntry() throws Exception {
        // Create a test entry
        DiaryEntry entry = new DiaryEntry("Test Entry", "This is test content for the diary entry.");
        entry.addTag("test");
        entry.addTag("java");
        entry.setMood("😊 Happy");
        entry.setFavorite(true);

        // Save the entry
        fileIOService.saveEntrySync(entry);

        // Verify file was created
        List<Path> files;
        try (var stream = Files.list(testEntriesDir)) {
            files = stream.toList();
        }
        assertEquals(1, files.size());

        // Load entries
        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();

        // Verify loaded entry
        assertEquals(1, loadedEntries.size());
        DiaryEntry loadedEntry = loadedEntries.get(0);

        assertEquals(entry.getTitle(), loadedEntry.getTitle());
        assertEquals(entry.getContent(), loadedEntry.getContent());
        assertEquals(entry.getTags().size(), loadedEntry.getTags().size());
        assertEquals(entry.getMood(), loadedEntry.getMood());
        assertEquals(entry.isFavorite(), loadedEntry.isFavorite());
    }

    @Test
    void testSaveMultipleEntries() throws Exception {
        // Create multiple test entries
        DiaryEntry entry1 = new DiaryEntry("Entry 1", "Content 1");
        DiaryEntry entry2 = new DiaryEntry("Entry 2", "Content 2");
        DiaryEntry entry3 = new DiaryEntry("Entry 3", "Content 3");

        // Save entries
        fileIOService.saveEntrySync(entry1);
        fileIOService.saveEntrySync(entry2);
        fileIOService.saveEntrySync(entry3);

        // Verify files were created
        List<Path> files;
        try (var stream = Files.list(testEntriesDir)) {
            files = stream.toList();
        }
        assertEquals(3, files.size());

        // Load all entries
        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();
        assertEquals(3, loadedEntries.size());
    }

    @Test
    void testUpdateEntry() throws Exception {
        // Create and save entry
        DiaryEntry entry = new DiaryEntry("Original Title", "Original content");
        fileIOService.saveEntrySync(entry);

        // Update entry
        entry.setTitle("Updated Title");
        entry.setContent("Updated content");
        entry.addTag("updated");

        fileIOService.updateEntry(entry);

        // Load and verify update
        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();
        assertEquals(1, loadedEntries.size());

        DiaryEntry loadedEntry = loadedEntries.get(0);
        assertEquals("Updated Title", loadedEntry.getTitle());
        assertEquals("Updated content", loadedEntry.getContent());
        assertTrue(loadedEntry.getTags().contains("updated"));
    }

    @Test
    void testDeleteEntry() throws Exception {
        // Create and save entry
        DiaryEntry entry = new DiaryEntry("To be deleted", "This will be deleted");
        fileIOService.saveEntrySync(entry);

        // Verify entry exists
        List<Path> filesBefore;
        try (var stream = Files.list(testEntriesDir)) {
            filesBefore = stream.toList();
        }
        assertEquals(1, filesBefore.size());

        // Delete entry
        fileIOService.deleteEntry(entry);

        // Verify entry was deleted
        List<Path> filesAfter;
        try (var stream = Files.list(testEntriesDir)) {
            filesAfter = stream.toList();
        }
        assertEquals(0, filesAfter.size());
    }

    @Test
    void testLoadFromMetadata() throws Exception {
        // Create test metadata
        String metadataJson = """
            [
                {
                    "id": "test-id-1",
                    "title": "Test Entry 1",
                    "content": "Content 1",
                    "createdDate": "2024-01-15T10:30:00",
                    "modifiedDate": "2024-01-15T10:30:00",
                    "tags": ["test", "java"],
                    "favorite": true,
                    "mood": "😊 Happy"
                },
                {
                    "id": "test-id-2",
                    "title": "Test Entry 2",
                    "content": "Content 2",
                    "createdDate": "2024-01-16T14:45:00",
                    "modifiedDate": "2024-01-16T14:45:00",
                    "tags": ["personal"],
                    "favorite": false,
                    "mood": "😐 Neutral"
                }
            ]
            """;

        // Write metadata file
        Files.writeString(testDataDir.resolve("metadata.json"), metadataJson);

        // Create corresponding content files
        Files.writeString(testEntriesDir.resolve("test-id-1.txt"), "Test Entry 1\nTags:test,java\nMood:😊 Happy\nFavorite:true\n\nContent 1");
        Files.writeString(testEntriesDir.resolve("test-id-2.txt"), "Test Entry 2\nTags:personal\nMood:😐 Neutral\nFavorite:false\n\nContent 2");

        // Load entries
        List<DiaryEntry> entries = fileIOService.loadAllEntries();

        // Verify entries were loaded
        assertEquals(2, entries.size());

        // Verify first entry
        DiaryEntry entry1 = entries.stream().filter(e -> e.getId().equals("test-id-1")).findFirst().orElse(null);
        assertNotNull(entry1);
        assertEquals("Test Entry 1", entry1.getTitle());
        assertEquals("Content 1", entry1.getContent());
        assertEquals(2, entry1.getTags().size());
        assertTrue(entry1.getTags().contains("test"));
        assertTrue(entry1.getTags().contains("java"));
        assertTrue(entry1.isFavorite());
        assertEquals("😊 Happy", entry1.getMood());

        // Verify second entry
        DiaryEntry entry2 = entries.stream().filter(e -> e.getId().equals("test-id-2")).findFirst().orElse(null);
        assertNotNull(entry2);
        assertEquals("Test Entry 2", entry2.getTitle());
        assertEquals("Content 2", entry2.getContent());
        assertEquals(1, entry2.getTags().size());
        assertTrue(entry2.getTags().contains("personal"));
        assertFalse(entry2.isFavorite());
        assertEquals("😐 Neutral", entry2.getMood());
    }

    @Test
    void testLoadFromDirectoryScan() throws Exception {
        // Create test entry files directly
        String content1 = "First line of entry 1\nSecond line of entry 1";
        String content2 = "First line of entry 2\nSecond line of entry 2";

        // Create files with timestamp-based names
        String fileName1 = "entry1.txt";
        String fileName2 = "entry2.txt";

        Files.writeString(testEntriesDir.resolve(fileName1), "First line of entry 1\nTags:tag1,tag2\nMood:Happy\nFavorite:true\n\n" + content1);
        Files.writeString(testEntriesDir.resolve(fileName2), "First line of entry 2\nTags:tag3\nMood:Sad\nFavorite:false\n\n" + content2);

        // Delete metadata file to force directory scan
        Files.deleteIfExists(testDataDir.resolve("metadata.json"));

        // Load entries
        List<DiaryEntry> entries = fileIOService.loadAllEntries();

        // Verify entries were loaded
        assertEquals(2, entries.size());

        // Verify entries have correct titles (from first line)
        assertTrue(entries.stream().anyMatch(e -> e.getTitle().contains("First line of entry 1")));
        assertTrue(entries.stream().anyMatch(e -> e.getTitle().contains("First line of entry 2")));

        // Verify content
        assertTrue(entries.stream().anyMatch(e -> e.getContent().equals(content1)));
        assertTrue(entries.stream().anyMatch(e -> e.getContent().equals(content2)));

        // Verify tags
        assertTrue(entries.stream().anyMatch(e -> e.getTags().contains("tag1") && e.getTags().contains("tag2")));
        assertTrue(entries.stream().anyMatch(e -> e.getTags().contains("tag3")));

        // Verify mood and favorite
        assertTrue(entries.stream().anyMatch(e -> e.getMood().equals("Happy") && e.isFavorite()));
        assertTrue(entries.stream().anyMatch(e -> e.getMood().equals("Sad") && !e.isFavorite()));
    }

    @Test
    void testEntryWithSpecialCharacters() throws Exception {
        // Test with special characters in title and content
        String title = "Test Entry with Special Chars: & < > \" ' \\ /";
        String content = "Content with special chars: \nNew line\n\tTab\n\"Quotes\" & Ampersand";

        DiaryEntry entry = new DiaryEntry(title, content);
        entry.addTag("special");
        entry.addTag("test & tag");

        // Save entry
        fileIOService.saveEntrySync(entry);

        // Load entry
        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();
        assertEquals(1, loadedEntries.size());

        DiaryEntry loadedEntry = loadedEntries.get(0);
        assertEquals(title, loadedEntry.getTitle());
        assertEquals(content, loadedEntry.getContent());
        assertEquals(2, loadedEntry.getTags().size());
    }

    @Test
    void testEmptyEntry() throws Exception {
        // Test with empty content
        DiaryEntry entry = new DiaryEntry("Empty Entry", "");

        fileIOService.saveEntrySync(entry);

        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();
        assertEquals(1, loadedEntries.size());
        assertEquals("", loadedEntries.get(0).getContent());
    }

    @Test
    void testLargeEntry() throws Exception {
        // Test with large content
        StringBuilder largeContent = new StringBuilder();
        for (int i = 0; i < 1000; i++) {
            largeContent.append("Line ").append(i).append(": This is a test line for large content.\n");
        }

        DiaryEntry entry = new DiaryEntry("Large Entry", largeContent.toString());

        fileIOService.saveEntrySync(entry);

        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();
        assertEquals(1, loadedEntries.size());
        assertEquals(largeContent.toString(), loadedEntries.get(0).getContent());
    }

    @Test
    void testDuplicateTags() throws Exception {
        // Test with duplicate tags (should be handled gracefully)
        DiaryEntry entry = new DiaryEntry("Duplicate Tags", "Content");
        entry.addTag("duplicate");
        entry.addTag("duplicate"); // Adding same tag twice
        entry.addTag("unique");

        fileIOService.saveEntrySync(entry);

        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();
        assertEquals(1, loadedEntries.size());

        // The implementation may or may not filter duplicates
        // This test documents the current behavior
        List<String> tags = loadedEntries.get(0).getTags();
        assertEquals(2, tags.size());
        assertTrue(tags.contains("duplicate"));
        assertTrue(tags.contains("unique"));
    }

    @Test
    void testEntryWithFutureDate() throws Exception {
        // Test with future date (should be accepted but might generate warning)
        DiaryEntry entry = new DiaryEntry("Future Entry", "Content");

        // Set date to tomorrow
        LocalDateTime futureDate = LocalDateTime.now().plusDays(1);

        // Use reflection to set the date since it's normally set in constructor
        java.lang.reflect.Field createdDateField = DiaryEntry.class.getDeclaredField("createdDate");
        createdDateField.setAccessible(true);
        createdDateField.set(entry, futureDate);

        java.lang.reflect.Field modifiedDateField = DiaryEntry.class.getDeclaredField("modifiedDate");
        modifiedDateField.setAccessible(true);
        modifiedDateField.set(entry, futureDate);

        fileIOService.saveEntrySync(entry);

        // Should still save successfully
        List<DiaryEntry> loadedEntries = fileIOService.loadAllEntries();
        assertEquals(1, loadedEntries.size());
    }

    @Test
    void testCorruptedMetadata() throws Exception {
        // Test with corrupted metadata file
        String corruptedJson = "This is not valid JSON {";
        Files.writeString(testDataDir.resolve("metadata.json"), corruptedJson);

        // This should fall back to directory scanning
        // We need to create some entry files for it to find
        Files.writeString(testEntriesDir.resolve("test1.txt"), "Content 1\nTags:test\nMood:Neutral\nFavorite:false\n\nContent");

        // Should not throw exception
        List<DiaryEntry> entries = fileIOService.loadAllEntries();

        // Should have loaded the file from directory scan
        assertTrue(entries.size() >= 1);
    }

    @Test
    void testGetTotalStorageUsed() throws Exception {
        // Create test entries
        DiaryEntry entry1 = new DiaryEntry("Entry 1", "Content 1");
        DiaryEntry entry2 = new DiaryEntry("Entry 2", "Content 2");

        fileIOService.saveEntrySync(entry1);
        fileIOService.saveEntrySync(entry2);

        // Get storage used
        long storageUsed = fileIOService.getTotalStorageUsed();

        // Should be greater than 0
        assertTrue(storageUsed > 0, "Storage used should be greater than 0");

        // Create a larger entry
        StringBuilder largeContent = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            largeContent.append("This is line ").append(i).append("\n");
        }

        DiaryEntry largeEntry = new DiaryEntry("Large Entry", largeContent.toString());
        fileIOService.saveEntrySync(largeEntry);

        // Storage should have increased
        long newStorageUsed = fileIOService.getTotalStorageUsed();
        assertTrue(newStorageUsed > storageUsed, "Storage should increase after adding large entry");
    }

    @Test
    void testExportService() throws Exception {
        // Create test entries
        DiaryEntry entry1 = new DiaryEntry("Entry 1", "Content 1");
        DiaryEntry entry2 = new DiaryEntry("Entry 2", "Content 2");

        // Create export path
        Path exportPath = tempDir.resolve("export.txt");

        // Get entries list
        List<DiaryEntry> entries = List.of(entry1, entry2);

        // Create and run the export task directly
        Task<Void> exportTask = fileIOService.createExportTask(entries, exportPath);

        // Run the task in the current thread for the test
        exportTask.run();

        // Verify export file was created
        assertTrue(Files.exists(exportPath));

        // Verify content
        String exportedContent = Files.readString(exportPath);
        assertTrue(exportedContent.contains("Entry 1"));
        assertTrue(exportedContent.contains("Entry 2"));
        assertTrue(exportedContent.contains("Content 1"));
        assertTrue(exportedContent.contains("Content 2"));
    }

    @Test
    void testFileNaming() throws Exception {
        // Test that filenames are generated correctly
        DiaryEntry entry = new DiaryEntry("Test Entry Title", "Content");

        // Get the generated filename
        fileIOService.saveEntrySync(entry);

        // List files in entries directory
        List<Path> files;
        try (var stream = Files.list(testEntriesDir)) {
            files = stream.toList();
        }
        assertEquals(1, files.size());

        Path file = files.get(0);
        String fileName = file.getFileName().toString();

        // Should be the entry's ID
        assertEquals(entry.getId() + ".txt", fileName);
    }

    @Test
    void testErrorHandling() {
        // Test with invalid file operations
        // This test verifies that exceptions are thrown appropriately

        // Try to load from a non-existent directory by creating a new service instance
        // with a path that is intentionally invalid and not created.
        Path nonExistentDir = tempDir.resolve("nonexistent");
        FileIOService badService = new FileIOService(nonExistentDir);

        // Should throw exception when trying to load because the directory doesn't exist
        // and the service will try to create it, but we'll make it fail by using a file as the path
        assertThrows(Exception.class, () -> {
            Path fileAsDir = tempDir.resolve("fileAsDir");
            Files.createFile(fileAsDir);
            new FileIOService(fileAsDir); // This should throw a runtime exception
        });
    }
}