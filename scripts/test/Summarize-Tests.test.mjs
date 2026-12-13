import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { decode, parseReport, readReports, summarize } from '../Summarize-Tests.mjs';

const passing = `<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.pockethub.core.FailuresTest" tests="3" skipped="0" failures="0" errors="0" timestamp="2026-12-12T22:30:00" hostname="runner" time="0.25">
  <properties/>
  <testcase name="networkFailuresSayWhatToCheck" classname="com.pockethub.core.FailuresTest" time="0.1"/>
  <testcase name="catchingKeepsCancellation" classname="com.pockethub.core.FailuresTest" time="0.1"/>
  <testcase name="blankMessages" classname="com.pockethub.core.FailuresTest" time="0.05"/>
  <system-out><![CDATA[]]></system-out>
</testsuite>`;

const failing = `<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.pockethub.launcher.data.LiveEnvironmentTest" tests="2" skipped="1" failures="1" errors="0" time="1.5">
  <testcase name="autoPicksHome" classname="com.pockethub.launcher.data.LiveEnvironmentTest" time="1.2">
    <failure message="java.lang.AssertionError: expected:&lt;HOME&gt; but was:&lt;REMOTE&gt;&#10;second line" type="java.lang.AssertionError">java.lang.AssertionError
	at org.junit.Assert.fail(Assert.java:89)</failure>
  </testcase>
  <testcase name="skipped" classname="com.pockethub.launcher.data.LiveEnvironmentTest" time="0">
    <skipped/>
  </testcase>
</testsuite>`;

test('decodes the entities Gradle writes', () => {
  assert.equal(decode('a &lt;b&gt; &amp; &quot;c&quot; &#10;&#x41;'), 'a <b> & "c" \nA');
  assert.equal(decode('&unknown; &#xZZ;'), '&unknown; &#xZZ;');
});

test('reads counts and failed tests from one report', () => {
  assert.deepEqual(parseReport(passing), { tests: 3, failed: 0, skipped: 0, seconds: 0.25, failures: [] });
  const report = parseReport(failing);
  assert.equal(report.failed, 1);
  assert.equal(report.skipped, 1);
  assert.deepEqual(report.failures, [{ test: 'com.pockethub.launcher.data.LiveEnvironmentTest.autoPicksHome', message: 'java.lang.AssertionError: expected:<HOME> but was:<REMOTE>' }]);
  assert.equal(parseReport('<html></html>'), null);
});

test('summarizes each module and lists failures without letting them look like HTML', () => {
  const text = summarize([{ name: 'core', reports: [parseReport(passing)] }, { name: 'app', reports: [parseReport(failing)] }, { name: 'missing', reports: [] }]);
  assert.match(text, /\| core \| 3 \| 0 \| 0 \| 0\.3 s \|/);
  assert.match(text, /\| app \| 2 \| \*\*1\*\* \| 1 \| 1\.5 s \|/);
  assert.match(text, /\| missing \| no results \|/);
  assert.match(text, /- `com\.pockethub\.launcher\.data\.LiveEnvironmentTest\.autoPicksHome`: java\.lang\.AssertionError: expected:&lt;HOME&gt; but was:&lt;REMOTE&gt;/);
});

test('reads every report in nested folders and tolerates a folder that is not there', () => {
  const root = mkdtempSync(join(tmpdir(), 'results-'));
  mkdirSync(join(root, 'nested'));
  writeFileSync(join(root, 'TEST-a.xml'), passing);
  writeFileSync(join(root, 'nested', 'TEST-b.xml'), failing);
  writeFileSync(join(root, 'binary.bin'), 'ignored');
  assert.equal(readReports(root).length, 2);
  assert.deepEqual(readReports(join(root, 'absent')), []);
});
