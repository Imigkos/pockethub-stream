// Writes the short "what's new" text for a release from the pull requests merged since the last one.
// A PR body line "Release note: <text>" replaces its title; "Release note: none" leaves it out.
import { writeFile } from 'node:fs/promises';

const repo = process.env.GITHUB_REPOSITORY;
const headers = { Authorization: `Bearer ${process.env.GH_TOKEN}`, Accept: 'application/vnd.github+json' };
const api = async path => {
  const response = await fetch(`https://api.github.com/${path}`, { headers });
  if (response.status === 404) return null;
  if (!response.ok) throw Error(`GitHub answered HTTP ${response.status} for ${path}`);
  return response.json();
};

let since = null;
const latest = await api(`repos/${repo}/releases/latest`);
if (latest) {
  const commit = await api(`repos/${repo}/commits/${latest.target_commitish}`);
  since = commit?.commit.committer.date ?? latest.created_at;
}
const query = `repo:${repo} is:pr is:merged base:main` + (since ? ` merged:>${since}` : '');
const found = await api(`search/issues?per_page=50&sort=updated&q=${encodeURIComponent(query)}`);
const lines = [];
for (const pr of found?.items ?? []) {
  const note = pr.body?.match(/^\s*release note:\s*(.+)$/im)?.[1].trim();
  if (note && /^none\.?$/i.test(note)) continue;
  lines.push(`- ${(note || pr.title).replace(/\s+/g, ' ').slice(0, 200)}`);
}
let text = lines.length ? lines.join('\n') : '- Small fixes and improvements.';
while (Buffer.byteLength(text) > 3900) text = text.slice(0, text.lastIndexOf('\n'));
await writeFile(process.argv[2] || 'release-notes.md', text + '\n');
console.log(text);
