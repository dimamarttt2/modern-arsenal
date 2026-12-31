"""Discord's API for our scripts. The bot's token is the only line of scripts/discord.token (not in git)."""
import json
import re
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
API = 'https://discord.com/api/v10'
ADMIN = 1 << 3


def token():
    path = ROOT / 'scripts/discord.token'
    text = path.read_text('utf-8-sig').strip() if path.exists() else ''
    if not re.fullmatch(r'[\w-]+\.[\w-]+\.[\w-]+', text):
        sys.exit(f"Put the bot's token (Bot > Reset Token), one line, into {path}")
    return text


def call(method, path, data=None):
    headers = {'Authorization': 'Bot ' + token(), 'User-Agent': 'DiscordBot (https://discord.com/developers, 1.0)',
               'Content-Type': 'application/json'}
    body = None if data is None else json.dumps(data).encode()
    while True:
        try:
            with urllib.request.urlopen(urllib.request.Request(API + path, body, headers, method=method), timeout=30) as r:
                answer = r.read()
                return json.loads(answer) if answer else None
        except urllib.error.HTTPError as e:
            text = e.read().decode('utf-8', 'replace')
            if e.code == 429:
                time.sleep(json.loads(text)['retry_after'] + 0.2)
                continue
            sys.exit(f'Discord answered {e.code} to {method} {path}: {text[:600]}')


def find_guild(wanted=''):
    """The server the bot runs, by id when it is on several."""
    guilds = [g for g in call('GET', '/users/@me/guilds') if not wanted or g['id'] == wanted]
    if len(guilds) != 1:
        sys.exit('The bot is on these servers, choose one with --guild: ' + (', '.join(f"{g['name']} {g['id']}" for g in guilds) or 'none'))
    if not int(guilds[0]['permissions']) & ADMIN:
        sys.exit(f"The bot is not an administrator on {guilds[0]['name']}")
    return call('GET', '/guilds/' + guilds[0]['id'])
