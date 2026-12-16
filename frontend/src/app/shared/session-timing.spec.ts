import { describe, expect, it } from 'vitest';
import { getSessionTiming } from './session-timing';

describe('getSessionTiming', () => {
  const startsAt = '2026-12-14T10:00:00';

  it('does not label a future session', () => {
    expect(getSessionTiming(startsAt, 50, '2026-12-14T09:59:59')).toBeNull();
  });

  it('labels a session as in progress until its scheduled duration ends', () => {
    expect(getSessionTiming(startsAt, 50, '2026-12-14T10:00:00')).toBe('IN_PROGRESS');
    expect(getSessionTiming(startsAt, 50, '2026-12-14T10:49:59')).toBe('IN_PROGRESS');
  });

  it('labels a session as completed at its end time', () => {
    expect(getSessionTiming(startsAt, 50, '2026-12-14T10:50:00')).toBe('COMPLETED');
  });
});
