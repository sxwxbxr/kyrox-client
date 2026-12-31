#!/bin/sh
# Pushes made-up examples into an empty folder on this computer; nothing leaves it.
hook=$(cd "$(dirname "$0")" && pwd)/pre-push.sh
dir=$(mktemp -d); trap 'rm -rf "${dir:?}"' EXIT
failed=0
try() { # name, expected result, file, content, address of the author
    rm -rf "${dir:?}/work" "${dir:?}/there"; git init -q --bare "$dir/there"; git init -q "$dir/work"; cd "$dir/work" || exit 1
    git config core.autocrlf false; git config user.name t; git config user.email "${5:-1+t@users.noreply.github.com}"; git config commit.gpgsign false
    cp "$hook" .git/hooks/pre-push; chmod +x .git/hooks/pre-push
    mkdir -p .git/info; echo madeupname > .git/info/private-words
    echo fine > fine.txt; git add .; git commit -qm first
    mkdir -p "$(dirname "$3")"; printf '%s\n' "$4" > "$3"; git add -f .; git commit -qm second
    # Taken out again, but still in the history.
    git rm -q --cached "$3"; git commit -qm third
    if git push -q "$dir/there" HEAD:refs/heads/main 2> "$dir/out"; then got=passes; else got=stops; fi
    if [ $got = "$2" ]; then echo "ok   $1 $got"; else echo "FAIL $1 $got"; cat "$dir/out"; failed=1; fi
    [ ${#4} -gt 4 ] && grep -qF -e "$4" "$dir/out" && { echo "FAIL $1 shows the value"; failed=1; }
    cd / || exit 1
}
a=@ d=. c=: u=Users
try harmless passes a.txt 'noreply@anthropic.com 1+t@users.noreply.github.com 127.0.0.1 ::1 2001:db8::1 203.0.113.7 12:30:45 a::b Kyrox::run Mekanism-1.21.1-10.7.19.85.jar {1, 2, 3, 4}'
try wrapper passes gradle/wrapper/gradle-wrapper.jar x
try webhook stops a.txt "https://discord.com/api/web""hooks/123456789012345678/made-up"
try token stops a.txt "gh""p_0123456789012345678901234567890123456"
try key stops a.txt "-----BEGIN RSA PRIVATE"" KEY-----"
try mail stops a.txt "someone${a}mail.example-shop.net"
try author stops a.txt text "someone${a}mail.example-shop.net"
try path stops a.txt "C$c\\$u\\somebody\\file"
try ipv4 stops a.txt "address 192${d}168${d}7${d}9"
try ipv6 stops a.txt "address 2a0f${c}1234${c}5678${c}${c}42"
try bytes stops a.txt "{0x2a, 0x0f, 0x12"", 0x34, 0x56, 0x78}"
try name stops a.txt "by MadeUpName himself"
try folder stops src/com/madeupname/A.txt x
try properties stops config/kyrox.properties x=1
try backup stops config/kyrox.properties.bak x
try temporary stops config/kyrox-welt-0a.properties.tmp x
try log stops run/x.log text
try jar stops libs/foreign.jar x
exit $failed
