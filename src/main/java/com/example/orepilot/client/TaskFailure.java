package com.example.orepilot.client;

import net.minecraft.network.chat.Component;

final class TaskFailure extends RuntimeException {
    final Component reason;
    final String key;

    TaskFailure(Component reason) {
        this("", reason);
    }

    private TaskFailure(String key, Component reason) {
        super(reason.getString());
        this.reason = reason;
        this.key = key;
    }

    static TaskFailure pause(String key, Object... args) {
        return new TaskFailure(key, Component.translatable("error.orepilot." + key, args));
    }
}
