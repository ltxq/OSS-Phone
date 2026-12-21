package dev.pocketphone.tiktok.web;

import java.util.concurrent.ScheduledThreadPoolExecutor;

final class DaemonThreads {

	private DaemonThreads() {
	}

	static Thread start(String name, Runnable task) {
		Thread thread = create(name, task);
		thread.start();
		return thread;
	}

	static ScheduledThreadPoolExecutor executor(String name) {
		ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, task -> create(name, task));
		executor.setRemoveOnCancelPolicy(true);
		executor.setRejectedExecutionHandler((task, pool) -> {
		});
		return executor;
	}

	private static Thread create(String name, Runnable task) {
		Thread thread = new Thread(task, "pocketphone-tiktok-" + name);
		thread.setDaemon(true);
		return thread;
	}
}
