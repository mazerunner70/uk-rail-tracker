import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildDisruptionAlternatives,
  classifyDisruptionIssue,
} from '../../src/board/disruptionAlternatives.js';

test('classifyDisruptionIssue follows KDD-012 enum precedence', () => {
  assert.equal(
    classifyDisruptionIssue({ cancelled: true, terminatedShort: true, delayMinutes: 25 }),
    'CANCELLED',
  );
  assert.equal(
    classifyDisruptionIssue({ cancelled: false, terminatedShort: true, delayMinutes: 0 }),
    'TERMINATED_SHORT',
  );
  assert.equal(
    classifyDisruptionIssue({ cancelled: false, terminatedShort: false, delayMinutes: 10 }),
    'HEAVILY_DELAYED',
  );
  assert.equal(
    classifyDisruptionIssue({ cancelled: false, terminatedShort: false, delayMinutes: 9 }),
    null,
  );
});

test('buildDisruptionAlternatives returns ranked catchable trains excluding affected and cancelled', () => {
  const result = buildDisruptionAlternatives({
    affectedService: { guid: 'svc-affected', runDate: '2026-12-28' },
    cancelled: true,
    terminatedShort: false,
    delayMinutes: 0,
    destinationCrs: 'EUS',
    candidates: [
      {
        guid: 'svc-affected',
        runDate: '2026-12-28',
        originCrs: 'COV',
        destinationCrs: 'EUS',
        scheduledDeparture: '18:00',
        expectedDeparture: null,
        platform: '1',
        delayMinutes: 0,
        cancelled: true,
      },
      {
        guid: 'svc-cancelled',
        runDate: '2026-12-28',
        originCrs: 'COV',
        destinationCrs: 'EUS',
        scheduledDeparture: '18:05',
        expectedDeparture: null,
        platform: '1',
        delayMinutes: 0,
        cancelled: true,
      },
      {
        guid: 'svc-later',
        runDate: '2026-12-28',
        originCrs: 'COV',
        destinationCrs: 'EUS',
        scheduledDeparture: '18:25',
        expectedDeparture: '18:28',
        platform: '2',
        delayMinutes: 3,
        cancelled: false,
      },
      {
        guid: 'svc-soon',
        runDate: '2026-12-28',
        originCrs: 'COV',
        destinationCrs: 'EUS',
        scheduledDeparture: '18:12',
        expectedDeparture: '18:12',
        platform: '1',
        delayMinutes: 0,
        cancelled: false,
      },
      {
        guid: 'svc-wrong-dest',
        runDate: '2026-12-28',
        originCrs: 'COV',
        destinationCrs: 'BHM',
        scheduledDeparture: '18:10',
        expectedDeparture: '18:10',
        platform: '3',
        delayMinutes: 0,
        cancelled: false,
      },
    ],
  });

  assert.ok(result);
  assert.equal(result.issue, 'CANCELLED');
  assert.deepEqual(result.affectedService, {
    guid: 'svc-affected',
    runDate: '2026-12-28',
  });
  assert.deepEqual(
    result.alternatives.map((a) => a.guid),
    ['svc-soon', 'svc-later'],
  );
});

test('buildDisruptionAlternatives returns null when service is not disrupted', () => {
  const result = buildDisruptionAlternatives({
    affectedService: { guid: 'svc-ok', runDate: '2026-12-28' },
    cancelled: false,
    terminatedShort: false,
    delayMinutes: 4,
    destinationCrs: 'EUS',
    candidates: [],
  });
  assert.equal(result, null);
});
