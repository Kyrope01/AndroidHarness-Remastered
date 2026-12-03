# TMP

Reference material for the UI remaster. Nothing in this folder is part of the
app or its Gradle build.

## kraft

`kraft/` is a git submodule of <https://github.com/burkido/kraft> (MIT), a
Compose Multiplatform library of UI effects: thinking orbs, border beam, liquid
metal, gooey, voice glow and image generation.

Populate it after a fresh checkout:

    git submodule update --init

Move it to a newer upstream commit:

    git -C TMP/kraft fetch origin
    git -C TMP/kraft checkout <commit>
    git add TMP/kraft
