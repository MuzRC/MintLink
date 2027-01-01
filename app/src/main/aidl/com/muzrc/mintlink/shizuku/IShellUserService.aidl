package com.muzrc.mintlink.shizuku;

import android.os.ParcelFileDescriptor;

interface IShellUserService {
    void destroy() = 16777114;
    String runShell(String command) = 1;
    String installApkFd(in ParcelFileDescriptor pfd, long sizeBytes) = 2;
}
