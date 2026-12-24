package com.donzyx.ide.engine.phonecontrol;

interface IPhoneControlService {
    int execCommand(String command);
    String execCapture(String command);
    byte[] captureScreenPng();
    void destroy();
}
