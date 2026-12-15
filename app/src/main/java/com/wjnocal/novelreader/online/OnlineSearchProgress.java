package com.wjnocal.novelreader.online;

import java.util.List;

public interface OnlineSearchProgress {
    /** One completed source per callback, including empty results. Called on a search worker. */
    void onSourceComplete(List<OnlineBookResult> results, int completed, int total);
}
