#!/data/data/com.termux/files/usr/bin/bash
echo "== CPU =="; uname -m
echo "== Storage =="; df -h ~ | tail -1
echo "== Memory =="; free -m | head -2
echo "== Java =="; (java -version 2>&1 | head -1) || echo "java NOT FOUND"
echo "== Git =="; git --version
echo "== Android tools =="; (command -v aapt2 || echo "aapt2 NOT FOUND")
