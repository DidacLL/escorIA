package escoria.toolkit;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WindowsApplicationsTest {

    @Test
    void preservesUnicodeAndDistinctIdsForIdenticalTitles() throws IOException {
        var entries = WindowsApplications.parseEntries("""
            [
              {"AppID": "first!Application", "Name": "Edició"},
              {"AppID": "second!Application", "Name": "Edició"},
              {"AppID": "first!Application", "Name": "Duplicate"},
              {"AppID": "", "Name": "Unnamed entry"},
              {"AppID": "absent!Application"}
            ]
            """);

        assertEquals(List.of(
            new DesktopApplications.Application("first!Application", "Edició"),
            new DesktopApplications.Application("second!Application", "Edició")
        ), entries);
    }

    @Test
    void distinguishesAnEmptyListFromInvalidCommandOutput() throws IOException {
        assertEquals(List.of(), WindowsApplications.parseEntries("[]"));
        assertThrows(IOException.class, () -> WindowsApplications.parseEntries("[] unexpected output"));
        assertThrows(IOException.class, () -> WindowsApplications.parseEntries("{}"));
    }
}
