#!/bin/sh
# Makes a game folder safe to run beside another game: silent, small, capped, no early window. usage: tools/quiet.sh <game folder>
set -e
cd "$1"; mkdir -p config; touch options.txt
opt() { grep -v "^$1:" options.txt > options.tmp || true; echo "$1:$2" >> options.tmp; mv options.tmp options.txt; }
opt soundCategory_master 0.0; opt fullscreen false; opt maxFps 30; opt renderDistance 5; opt simulationDistance 5
opt pauseOnLostFocus false; opt tutorialStep none; opt enableVsync false; opt inactivityFpsLimit '"minimized"'
opt overrideWidth 854; opt overrideHeight 480
if [ -f config/fml.toml ]; then sed -i 's/^earlyWindowControl.*/earlyWindowControl = false/' config/fml.toml; else echo 'earlyWindowControl = false' > config/fml.toml; fi
grep -E "^(soundCategory_master|fullscreen|maxFps|renderDistance|pauseOnLostFocus):" options.txt; grep earlyWindowControl config/fml.toml
