// Release smoke/profiling uses the published APK; functional tests use its source-matched test build.
module.exports = async ({github, context, core}) => {
  const fs = require('node:fs');
  const ownerRepo = {owner: context.repo.owner, repo: context.repo.repo};
  let run;
  for (let attempt = 0; attempt < 90; attempt++) {
    const result = await github.rest.actions.listWorkflowRuns({...ownerRepo, workflow_id: 'android.yml', head_sha: context.sha, per_page: 30});
    run = result.data.workflow_runs.find(candidate => candidate.head_sha === context.sha && candidate.head_branch === context.ref.replace('refs/heads/', ''));
    if (run?.status === 'completed') break;
    await new Promise(resolve => setTimeout(resolve, 10000));
  }
  if (!run || run.status !== 'completed' || run.conclusion !== 'success') throw Error('Android build/checks did not pass for this exact commit');
  async function download(runId, name, destination) {
    const result = await github.rest.actions.listWorkflowRunArtifacts({...ownerRepo, run_id: runId, name});
    const artifact = result.data.artifacts.find(item => item.name === name && !item.expired);
    if (!artifact) throw Error(`Missing ${name}`);
    const response = await github.rest.actions.downloadArtifact({...ownerRepo, artifact_id: artifact.id, archive_format: 'zip'});
    fs.writeFileSync(destination, Buffer.from(response.data));
  }
  await download(run.id, 'PocketHub-installable', `${process.env.RUNNER_TEMP}/app.zip`);
  await download(run.id, 'PocketHub-native-tests', `${process.env.RUNNER_TEMP}/tests.zip`);
  // Only collect the one-off comparison when the profiling script changes.
  const changes = context.ref === 'refs/heads/main' ? [] :
    (await github.rest.repos.compareCommitsWithBasehead({...ownerRepo, basehead: `main...${context.sha}`})).data.files ?? [];
  if (changes.some(file => file.filename === 'scripts/Measure-Launcher.sh')) {
    await download(48171270079, 'PocketHub-installable', `${process.env.RUNNER_TEMP}/baseline.zip`);
    core.exportVariable('MEASURE_BASELINE', 'true');
  }
};
