# Phileas Documentation

The documentation files here are markdown files used by MkDocs.

To build the documentation website, first install MkDocs:

```
python3 -m venv venv
source ./venv/bin/activate
python3 -m pip install -r requirements.txt
```

Next, build the site:

```
mkdocs build
```

The build is strict: a broken link or anchor fails it, as it does in the pull request build.

To serve the documentation website while editing:

```
mkdocs serve --no-strict
```

Without `--no-strict`, the server stops at the first broken link or anchor.
