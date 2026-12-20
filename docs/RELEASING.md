# Release process

1. Choose the release version and move its changes from **Unreleased** into a dated section in [CHANGELOG.md](../CHANGELOG.md). Keep noteworthy changes grouped by type.
2. Align the version in `backend/pom.xml`, `frontend/package.json`, and the root package in `frontend/package-lock.json`. From `frontend`, `npm version <version> --no-git-tag-version` updates both npm files.
3. Merge the release preparation PR and wait for CI and CodeQL on the exact commit to be tagged. Record its full SHA and confirm the commit is on `main`.
4. Publish a GitHub Release using a `v`-prefixed tag. Include highlights, a screenshot from the tagged commit, and a link to the tagged local setup guide.

```bash
gh release create "v${version}" --target "$sha" --title "Java Deep Lab v${version}" --notes-file "$notes"
```

Use the release notes file at `$notes`, the bare semver version at `$version`, and the verified main commit at `$sha`. Confirm the published release and its tag commit on GitHub.
