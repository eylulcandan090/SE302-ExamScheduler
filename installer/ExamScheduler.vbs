' Starts Exam Scheduler without a console window.
Option Explicit
Dim sh, fso, dir
Set sh = CreateObject("WScript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
dir = fso.GetParentFolderName(WScript.ScriptFullName)
sh.CurrentDirectory = dir
On Error Resume Next
sh.Run "javaw -jar """ & dir & "\exam-scheduler.jar""", 0, False
If Err.Number <> 0 Then
    MsgBox "Java could not be started. Please install Java 21 or newer and try again.", 16, "Exam Scheduler"
End If
