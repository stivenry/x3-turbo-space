package com.x3turbospace.app;

import android.os.Bundle;

interface IShellUserService {
    void destroy() = 16777114;

    void exit() = 1;

    Bundle execShell(String command) = 2;

    String readThermalZones() = 3;

    String readSurfaceFlingerLatency(String layerHint) = 4;
}
