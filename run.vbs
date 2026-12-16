Option Explicit

Dim shell, fileSystem, projectFolder, command
Set shell = CreateObject("WScript.Shell")
Set fileSystem = CreateObject("Scripting.FileSystemObject")

projectFolder = fileSystem.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = projectFolder
command = "cmd.exe /d /c " & Chr(34) & Chr(34) & projectFolder & "\mvnw.cmd" _
    & Chr(34) & " clean compile exec:java" & Chr(34)
shell.Run command, 0, False
