// Interface exposed by ShizukuShell running in the Shizuku (ADB-level) process.
// Commands are passed as an argv array; the reply is a structured result.
package me.lucky.wasted;

import me.lucky.wasted.admin.privilege.ShellResult;

interface IRemoteShell {
    ShellResult execute(in String[] argv, long timeoutMs);
}
