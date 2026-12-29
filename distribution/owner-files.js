// Windows Installer JScript actions. The backup action runs before the old MSI is removed.
var fso = new ActiveXObject("Scripting.FileSystemObject");
var installer = new ActiveXObject("WindowsInstaller.Installer");
var SUCCESS = 1;
var FAILURE = 3;
var REPARSE_POINT = 1024;

function message(text, kind) {
    var record = installer.CreateRecord(1);
    record.StringData(0) = "[1]";
    record.StringData(1) = text;
    Session.Message(kind, record);
}

function childPath(parent, name) {
    if (!name || name === "." || name === ".." || /[\\/:]/.test(name)) {
        throw new Error("Unexpected file name in the legacy MSI: " + name);
    }
    return fso.BuildPath(parent, name);
}

function rejectReparsePoint(item) {
    if (item.Attributes & REPARSE_POINT) {
        throw new Error("Cannot safely upgrade an installation containing a junction or link: " + item.Path);
    }
}

// Read the cached MSI's inventory so that extra owner files are retained even in
// directories that also contain shipped files. Directory names use MSI's short|long syntax.
function installedFiles(database) {
    var parents = {};
    var names = {};
    var componentDirectories = {};
    var owned = {};
    var view = database.OpenView("SELECT * FROM Directory");
    view.Execute();
    var row;
    while ((row = view.Fetch()) != null) {
        var id = row.StringData(1);
        parents[id] = row.StringData(2);
        names[id] = longName(row.StringData(3).split(":")[0]);
    }
    view.Close();

    view = database.OpenView("SELECT * FROM Component");
    view.Execute();
    while ((row = view.Fetch()) != null) {
        componentDirectories[row.StringData(1)] = row.StringData(3);
    }
    view.Close();

    view = database.OpenView("SELECT * FROM File");
    view.Execute();
    while ((row = view.Fetch()) != null) {
        var directory = componentDirectories[row.StringData(2)];
        var file = longName(row.StringData(3));
        var relative = childPath("", file);
        while (directory && directory !== "INSTALLDIR") {
            if (names[directory] !== ".") relative = childPath("", names[directory]) + "\\" + relative;
            directory = parents[directory];
        }
        if (directory === "INSTALLDIR") owned["file:" + relative.toLowerCase()] = true;
    }
    view.Close();
    return owned;
}

function longName(name) {
    var parts = name.split("|");
    return parts[parts.length - 1];
}

function ensureFolder(path) {
    if (!fso.FolderExists(path)) {
        ensureFolder(fso.GetParentFolderName(path));
        fso.CreateFolder(path);
    }
    rejectReparsePoint(fso.GetFolder(path));
}

function isTransientRuntimeFile(relativePath) {
    var lower = relativePath.toLowerCase();
    return lower === "core.sock"
        || lower === ".dashboard\\core.sock"
        || lower === ".dashboard\\instance.lock"
        || lower === ".companion\\core.sock"
        || lower === ".companion\\instance.lock";
}

function copyOwnerTree(source, destination, relative, owned, restoring) {
    rejectReparsePoint(source);
    for (var files = new Enumerator(source.Files); !files.atEnd(); files.moveNext()) {
        var file = files.item();
        var relFile = childPath(relative, file.Name);
        if (!restoring && isTransientRuntimeFile(relFile)) continue;
        rejectReparsePoint(file);
        var key = "file:" + relFile.toLowerCase();
        if (owned[key]) continue;
        ensureFolder(destination);
        var target = childPath(destination, file.Name);
        if (restoring && (fso.FileExists(target) || fso.FolderExists(target))) {
            throw new Error("The new package already occupies " + target);
        }
        fso.CopyFile(file.Path, target, false);
    }
    for (var folders = new Enumerator(source.SubFolders); !folders.atEnd(); folders.moveNext()) {
        var folder = folders.item();
        if (!restoring && folder.Name.indexOf(".setup-") === 0) continue;
        copyOwnerTree(folder, childPath(destination, folder.Name), childPath(relative, folder.Name), owned, restoring);
    }
}

function requireStopped(root) {
    var wmi = GetObject("winmgmts:\\\\.\\root\\cimv2");
    var processes = wmi.ExecQuery("SELECT ExecutablePath FROM Win32_Process WHERE Name = 'escorIA.exe' OR Name = 'escorIA-core.exe' OR Name = 'escorIA-dashboard.exe' OR Name = 'escorIA-companion.exe'");
    for (var matches = new Enumerator(processes); !matches.atEnd(); matches.moveNext()) {
        var executable = matches.item().ExecutablePath;
        if (executable && fso.GetParentFolderName(executable).toLowerCase() === root.toLowerCase()) {
            throw new Error("Use Exit escorIA in the notification area to close the application before upgrading.");
        }
    }
}

function backupOwnerFiles() {
    try {
        var upgrade = Session.Property("JP_UPGRADABLE_FOUND");
        var downgrade = Session.Property("JP_DOWNGRADABLE_FOUND");
        var product = upgrade && downgrade ? "" : upgrade || downgrade;
        if (!/^\{[0-9a-f-]{36}\}$/i.test(product)) {
            throw new Error("Cannot identify one existing escorIA installation.");
        }
        var previousRoot = installer.ProductInfo(product, "InstallLocation");
        if (!previousRoot || !fso.FolderExists(previousRoot)) {
            throw new Error("Cannot locate the existing escorIA installation.");
        }
        previousRoot = fso.GetFolder(previousRoot).Path.replace(/\\$/, "");
        var installed = fso.GetFolder(previousRoot);
        if (installed.IsRootFolder || !fso.FileExists(childPath(installed.Path, "escorIA.exe"))) {
            throw new Error("Cannot verify the existing escorIA installation directory.");
        }
        for (var ancestor = installed; !ancestor.IsRootFolder; ancestor = ancestor.ParentFolder) {
            rejectReparsePoint(ancestor);
        }
        requireStopped(previousRoot);

        var destination = Session.Property("INSTALLDIR") || previousRoot;
        Session.Property("INSTALLDIR") = destination;
        var local = new ActiveXObject("WScript.Shell").ExpandEnvironmentStrings("%LOCALAPPDATA%");
        if (!fso.FolderExists(local)) throw new Error("Cannot locate the current user's local application data.");
        var backup = childPath(local, "escorIA-upgrade-" + fso.GetTempName());
        if (backup.toLowerCase().indexOf(previousRoot.toLowerCase() + "\\") === 0) {
            throw new Error("The recovery copy would be inside the directory the old MSI removes.");
        }
        var database = installer.OpenDatabase(installer.ProductInfo(product, "LocalPackage"), 0);
        var owned = installedFiles(database);
        fso.CreateFolder(backup);
        message("escorIA upgrade recovery copy: " + backup, 0x04000000);
        copyOwnerTree(fso.GetFolder(previousRoot), backup, "", owned, false);
        Session.Property("EscoriaRestoreOwnerFiles") = backup + "|" + destination;
        return SUCCESS;
    } catch (failure) {
        message("escorIA could not back up the existing installation. " + failure.message, 0x01000000);
        return FAILURE;
    }
}

function restoreOwnerFiles() {
    var parts = Session.Property("CustomActionData").split("|");
    try {
        if (parts.length !== 2 || !fso.FolderExists(parts[0]) || !fso.FolderExists(parts[1])) {
            throw new Error("The recovery folder or new installation is unavailable.");
        }
        copyOwnerTree(fso.GetFolder(parts[0]), parts[1], "", {}, true);
        try {
            fso.DeleteFolder(parts[0], true);
        } catch (cleanupFailure) {
            message("escorIA restored owner files but could not remove temporary recovery folder " + parts[0], 0x04000000);
        }
        return SUCCESS;
    } catch (failure) {
        message("escorIA could not restore all owner files. The recovery copy is at " + parts[0] +
            ". " + failure.message, 0x01000000);
        return FAILURE;
    }
}
