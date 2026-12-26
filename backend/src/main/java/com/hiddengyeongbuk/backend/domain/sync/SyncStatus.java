package com.hiddengyeongbuk.backend.domain.sync;

public enum SyncStatus {
    SUCCESS,
    FAIL,
    PARTIAL;

    /** 성공이 하나도 없으면 FAIL, 섞였으면 PARTIAL. 할 일이 없었던 실행은 SUCCESS다. */
    public static SyncStatus of(int succeeded, int failed) {
        if (failed == 0) {
            return SUCCESS;
        }
        return succeeded == 0 ? FAIL : PARTIAL;
    }
}
