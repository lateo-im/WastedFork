// Interface exposed by RootShellService running in the libsu root (UID 0) context.
package me.lucky.wasted.admin.privilege;

import me.lucky.wasted.admin.privilege.ShellResult;

interface IRootShell {
    int getUid();
    ShellResult execute(in String[] argv, long timeoutMs);
}
