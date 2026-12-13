#!/usr/bin/env node
// Turns Gradle's JUnit XML results into a Markdown summary for the job page: one row per module (tests, failed,
// skipped, time), then every failed test with the first line of its failure.
// Usage: node scripts/Summarize-Tests.mjs <module>=<results folder> ... >> "$GITHUB_STEP_SUMMARY"
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

const named = { lt: '<', gt: '>', amp: '&', quot: '"', apos: "'" };

/** Decodes the XML entities Gradle writes in attribute values. */
export function decode(text) {
  return text.replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi, (match, name) => {
    if (name[0] !== '#') return named[name] ?? match;
    const code = name[1] === 'x' || name[1] === 'X' ? parseInt(name.slice(2), 16) : parseInt(name.slice(1), 10);
    return Number.isInteger(code) && code >= 0 && code <= 0x10ffff ? String.fromCodePoint(code) : match;
  });
}

function attributes(tag) {
  const result = {};
  for (const [, key, value] of tag.matchAll(/([\w:.-]+)="([^"]*)"/g)) result[key] = decode(value);
  return result;
}

/** One JUnit XML report: its counts and its failed tests, or null when the text is not a test suite. */
export function parseReport(xml) {
  const suite = xml.match(/<testsuite\b[^>]*>/);
  if (!suite) return null;
  const totals = attributes(suite[0]);
  const failures = [];
  for (const [, open, body] of xml.matchAll(/<testcase\b([^>]*?)(?:\/>|>([\s\S]*?)<\/testcase>)/g)) {
    const failure = body?.match(/<(failure|error)\b[^>]*>/);
    if (!failure) continue;
    const test = attributes(open);
    const message = attributes(failure[0]).message || failure[1];
    failures.push({ test: `${test.classname ?? totals.name}.${test.name}`, message: message.split('\n')[0].trim() });
  }
  return {
    tests: Number(totals.tests) || 0,
    failed: (Number(totals.failures) || 0) + (Number(totals.errors) || 0),
    skipped: Number(totals.skipped) || 0,
    seconds: Number(totals.time) || 0,
    failures,
  };
}

/** Every *.xml report under [folder], or an empty list when the folder doesn't exist (the tests never ran). */
export function readReports(folder) {
  if (!existsSync(folder)) return [];
  return readdirSync(folder).flatMap((name) => {
    const path = join(folder, name);
    if (statSync(path).isDirectory()) return readReports(path);
    return name.endsWith('.xml') ? [parseReport(readFileSync(path, 'utf8'))].filter(Boolean) : [];
  });
}

// GitHub hides text that looks like HTML tags, such as expected:<HOME>, and | breaks a table row.
const safe = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/\|/g, '\\|');

/** The Markdown summary for [modules]: a list of { name, reports }. */
export function summarize(modules) {
  const lines = ['### Unit tests', '', '| Module | Tests | Failed | Skipped | Time |', '| --- | ---: | ---: | ---: | ---: |'];
  const failures = [];
  for (const { name, reports } of modules) {
    if (reports.length === 0) {
      lines.push(`| ${safe(name)} | no results | | | |`);
      continue;
    }
    const sum = (key) => reports.reduce((total, report) => total + report[key], 0);
    const failed = sum('failed');
    lines.push(`| ${safe(name)} | ${sum('tests')} | ${failed ? `**${failed}**` : 0} | ${sum('skipped')} | ${sum('seconds').toFixed(1)} s |`);
    failures.push(...reports.flatMap((report) => report.failures));
  }
  if (failures.length > 0) {
    lines.push('', `**Failed tests (${failures.length})**`, '');
    for (const { test, message } of failures.slice(0, 50)) {
      lines.push(`- \`${test}\`${message ? `: ${safe(message.slice(0, 300))}` : ''}`);
    }
    if (failures.length > 50) lines.push(`- …and ${failures.length - 50} more; see the test-reports artifact.`);
  }
  return `${lines.join('\n')}\n`;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const modules = process.argv.slice(2).map((argument) => {
    const split = argument.indexOf('=');
    const name = split > 0 ? argument.slice(0, split) : argument;
    return { name, reports: readReports(split > 0 ? argument.slice(split + 1) : argument) };
  });
  process.stdout.write(summarize(modules));
}
