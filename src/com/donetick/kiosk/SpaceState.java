// SPDX-License-Identifier: Apache-2.0
package com.donetick.kiosk;

import android.graphics.Bitmap;
import java.util.*;

/** Everything My Space may render for a single profile. A null member means show only the message. */
final class SpaceState {
    final TaskData.Person person;
    final Bitmap photo;
    final List<TaskData.Task> tasks;
    final DailyProgress progress;
    final Rewards rewards;
    final String message, storeMessage;
    final boolean busy, canRetry, allowRedemption;

    SpaceState(TaskData data, TaskData.Person person, Bitmap photo, DailyProgress progress, Rewards rewards,
               String message, String storeMessage, boolean busy, boolean canRetry, boolean allowRedemption) {
        this.person = person;
        this.photo = photo;
        this.tasks = person == null ? Collections.emptyList() : data.filtered(person.id);
        this.progress = progress;
        this.rewards = rewards;
        this.message = message;
        this.storeMessage = storeMessage;
        this.busy = busy;
        this.canRetry = canRetry;
        this.allowRedemption = allowRedemption;
    }
}
