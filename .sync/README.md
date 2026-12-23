# Sync directory

Patches the assistant pushes land here; `.github/workflows/sync.yml` applies
them to the repo as real commits and dispatches the release build. The
directory is removed by the same commit that applies a patch.
