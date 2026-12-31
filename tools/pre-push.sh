#!/bin/sh
# Stops a push that would publish something private. Looks at every commit that the other side does not have yet, not only at the newest state.
# Names only the place, never the value. Install: tools/pre-push-install.sh, test: tools/pre-push-test.sh
null=0000000000000000000000000000000000000000
empty=$(git hash-object -t tree /dev/null)
bad=0
report() { echo "pre-push: $1" >&2; bad=1; }

secrets='(discord(app)?\.com/api/(v[0-9]+/)?webhooks/[0-9]{5,}|hooks\.slack\.com/services/[A-Z0-9]|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|sk-[A-Za-z0-9_-]{30,}|AKIA[0-9A-Z]{16}|xox[abpr]-[A-Za-z0-9-]{10,}|eyJ[A-Za-z0-9_-]{15,}\.eyJ[A-Za-z0-9_-]{15,}|-----BEGIN [A-Z ]*PRIVATE KEY)'
paths='([A-Za-z]:[\\/]+[Uu]sers[\\/]+[A-Za-z0-9]|/(home|Users)/[a-z][A-Za-z0-9._-]+/|/c/Users/[A-Za-z0-9]|/[a-z]/Repositories/)'
mail='[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}'
files='(^|/)kyrox[^/]*\.properties[^/]*$|\.log(\.[a-z]+)?$|(^|/)logs?/|(^|/)crash-reports/|\.env$|\.(pem|key|p12|jks)$'

# Names that must not get out, one per line. The list itself stays on this computer, in the folder of Git.
words=$(git rev-parse --path-format=absolute --git-common-dir)/info/private-words
[ -s "$words" ] || { echo "pre-push: $words is missing, write private names into it, one per line" >&2; exit 1; }

mails() { grep -aoE "$mail" | grep -viE '(^|[.+-])noreply@|@users\.noreply\.github\.com$|@example\.(com|org|net)$'; }
# Private IPv4 and every IPv6 except loopback and the documentation range, also written as bytes. A version of Mekanism looks like an IPv4.
addresses() {
    sed -E 's/([Mm]ekanism[^0-9]*([0-9.]+-)?)10\.[0-9]+\.[0-9]+\.[0-9]+/\1/g' | perl -ne '
        while (/(?<![\w.])(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?![\w.]*\d)/g) {
            $hit = 1 if $1 == 10 || $1 == 192 && $2 == 168 || $1 == 172 && $2 > 15 && $2 < 32 || $1 == 169 && $2 == 254 || $1 == 100 && $2 > 63 && $2 < 128;
        }
        while (/(?<![\w:.])((?:[0-9a-f]{0,4}:){2,7}[0-9a-f]{0,4})(?![\w:])/gi) {
            my ($a, @g) = ($1, split /:/, $1);
            next unless $a =~ /::/ || (() = $a =~ /:/g) == 7;
            next if $a =~ /:::/ || $a =~ /^::1?$/ || $a =~ /^2001:0?db8:/i || $a =~ /^[^:]*::$/ && $a !~ /^[23][0-9a-f]{3}::$/i;
            $hit = 1 if $a =~ /^(?:[23][0-9a-f]{3}|f[cd][0-9a-f]{2}|fe[89ab][0-9a-f]):/i;
        }
        while (/((?:\(byte\)\s*)?(?:0x[0-9a-f]{1,2}|-?\d{1,3})(?:\s*,\s*(?:\(byte\)\s*)?(?:0x[0-9a-f]{1,2}|-?\d{1,3})){3,15})/gi) {
            my $t = $1; my @b = map { (/^0x/i ? hex : $_) & 255 } $t =~ /0x[0-9a-f]+|-?\d+/gi;
            $hit = 1 if $b[0] == 192 && $b[1] == 168 || @b >= 6 && $b[0] >> 5 == 1 && $t =~ /0x/i;
        }
        END { exit !$hit }'
}

check() { # text on stdin, place
    cat > "$tmp"
    grep -aqE -e "$secrets" "$tmp" && report "$1: webhook, token or private key"
    grep -aqE -e "$paths" "$tmp" && report "$1: path of a user"
    mails < "$tmp" | grep -q . && report "$1: e-mail address"
    addresses < "$tmp" && report "$1: private IPv4 or IPv6 address"
    grep -aqiF -f "$words" "$tmp" && report "$1: private name"
}

tmp=$(mktemp) || exit 1
trap 'rm -f "$tmp" "$tmp.m"' EXIT
command -v perl > /dev/null || { echo "pre-push: perl is missing" >&2; exit 1; }
while read -r ref new remote old; do
    [ "$new" = $null ] && continue
    printf '%s\n' "$remote" | grep -qiF -f "$words" && report "private name in the name of a branch or tag"
    commits=$(git rev-list "$new" --not --remotes="$1") || exit 1
    for c in $commits; do
        at=$(git rev-parse --short "$c")
        git log -1 --format='%an%n%ae%n%cn%n%ce%n%B' "$c" > "$tmp.m"; check "$at, message or author" < "$tmp.m"
        base=$(git rev-parse -q --verify "$c^") || base=$empty
        names=$(git diff-tree -r --no-commit-id --name-only --diff-filter=d "$base" "$c")
        hit=$(printf '%s\n' "$names" | grep -E "$files") && report "$at: private file $hit"
        printf '%s\n' "$names" | grep -qiF -f "$words" && report "$at: private name in the path of a file"
        # The wrapper of Gradle is the only foreign jar that belongs here.
        hit=$(printf '%s\n' "$names" | grep -E '\.jar$' | grep -v '^gradle/wrapper/gradle-wrapper\.jar$\|/gradle/wrapper/gradle-wrapper\.jar$') && report "$at: jar $hit"
        git diff-tree -p -r --no-commit-id --no-color "$base" "$c" | grep -aE '^\+' | grep -avE '^\+\+\+ ' | cut -c2- > "$tmp.m"
        # Not at the end of a pipe: what it finds would be forgotten with the subshell.
        check "$at, a file" < "$tmp.m"
    done
done
[ $bad = 0 ] || echo "pre-push: nothing was pushed, see git show <commit>" >&2
exit $bad
