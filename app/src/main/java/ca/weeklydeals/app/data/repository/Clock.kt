package ca.weeklydeals.app.data.repository

/**
 * Source of UTC epoch milliseconds. Repositories take one so tests can pin timestamps;
 * production passes `System::currentTimeMillis`.
 */
public typealias Clock = () -> Long
