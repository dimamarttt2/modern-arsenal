"""Posts a version to #dev-updates, pinging the role Dev Ping only.

The text is docs/changelog/<version>.md, the version is mod_version of gradle.properties or --version.
A version is posted once. Publish it on GitHub first: the post links to its release.
Usage: python scripts/publish-discord.py [--version X.Y.Z] [--dry-run]
"""
import argparse
import re
import sys
import urllib.error
import urllib.request

from discord_api import ROOT, call, find_guild

RELEASE = 'https://github.com/dimamarttt2/modern-arsenal/releases/tag/v'
LIMIT = 2000

parser = argparse.ArgumentParser()
parser.add_argument('--version', default=re.search(r'^mod_version=(\S+)', (ROOT / 'gradle.properties').read_text('utf-8'), re.M)[1])
parser.add_argument('--dry-run', action='store_true')
args = parser.parse_args()
sys.stdout.reconfigure(encoding='utf-8')

try:
    urllib.request.urlopen(RELEASE + args.version, timeout=30).close()
except urllib.error.HTTPError as e:
    sys.exit(f'No release v{args.version} on GitHub ({e.code}): publish it there first')
notes = (ROOT / f'docs/changelog/{args.version}.md').read_text('utf-8').strip()
gid = find_guild()['id']
channel = next(c['id'] for c in call('GET', f'/guilds/{gid}/channels') if c['name'] == 'dev-updates')
role = next(r['id'] for r in call('GET', f'/guilds/{gid}/roles') if r['name'] == 'Dev Ping')
title = f'# Modern Arsenal {args.version}\n'
if any(title in m['content'] + '\n' for m in call('GET', f'/channels/{channel}/messages?limit=100')):
    sys.exit(f'{args.version} is in #dev-updates already')
tail = f'\n\n**Download:** <{RELEASE}{args.version}>\n<@&{role}>'
room = LIMIT - len(title) - len(tail)
if len(notes) > room:
    notes = notes[:room - 2].rsplit('\n', 1)[0] + '\n…'
text = title + notes + tail
print(text)
if not args.dry_run:
    message = call('POST', f'/channels/{channel}/messages', {'content': text, 'allowed_mentions': {'parse': [], 'roles': [role]}})
    call('POST', f"/channels/{channel}/messages/{message['id']}/crosspost")
    print('Posted')
