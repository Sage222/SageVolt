package com.example.shizuku;

import android.os.ParcelFileDescriptor;

interface IPrivilegedTelemetryService {
    void destroy() = 16777114;
    int getUid() = 1;
    ParcelFileDescriptor executeCommandStream(in String[] command) = 2;
    String executeCommand(in String[] command) = 3;
    ParcelFileDescriptor queryAllPackageStorageStats(in String[] packages) = 4;
    String clearPackageCache(String packageName) = 5;
}
