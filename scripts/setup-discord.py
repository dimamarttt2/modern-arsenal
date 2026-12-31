"""Sets up the mod's Discord server by docs/discord.md: roles, channels, tags, texts, AutoMod, onboarding, invite.

Shows what it would do; --apply does it. Adds what is missing and deletes nothing, so it can be run again.
The bot needs Administrator.
Usage: python scripts/setup-discord.py [--guild ID] [--apply]
"""
import argparse
import base64
import re
import sys

from discord_api import ADMIN, ROOT, call, find_guild

KICK, BAN, VIEW, SEND = 1 << 1, 1 << 2, 1 << 10, 1 << 11
MANAGE_MESSAGES, MENTION_EVERYONE, MANAGE_THREADS = 1 << 13, 1 << 17, 1 << 34
PUBLIC_THREADS, PRIVATE_THREADS, SEND_IN_THREADS, TIMEOUT = 1 << 35, 1 << 36, 1 << 38, 1 << 40
WRITE = SEND | SEND_IN_THREADS | PUBLIC_THREADS | PRIVATE_THREADS
TEXT, CATEGORY, NEWS, FORUM = 0, 4, 5, 15
KIND = {TEXT: 'text', NEWS: 'announcements', FORUM: 'forum'}

# top to bottom: permissions, colour, shown apart in the member list
ROLES = {
    'Developer': (ADMIN, 0xE67E22, True),
    'Moderator': (KICK | BAN | MANAGE_MESSAGES | MANAGE_THREADS | TIMEOUT, 0x3498DB, True),
    'Tester': (0, 0x9B59B6, False),
    'Builder': (0, 0x2ECC71, True),
    'Dev Ping': (0, 0, False),
}
STAFF_TAGS = {'Need info', 'Confirmed', 'Fixed', 'Planned', 'Done', 'Declined', 'Подтверждено', 'Исправлено'}
# section: channel, kind, topic, tags, who may see it (empty for all)
CHANNELS = {
    'INFO': [
        ('rules', TEXT, 'Rules of the server', [], []),
        ('start-here', TEXT, 'What the mod is, downloads, requirements', [], []),
        ('dev-updates', NEWS, 'Every new version of the mod', [], []),
    ],
    'COMMUNITY': [
        ('general', TEXT, 'Talk about the mod', [], []),
        ('showcase', TEXT, 'Screenshots and videos of your vehicles', [], []),
        ('schematics', FORUM, 'Vehicles ready to use. Post only files you made or may share, and credit the authors.',
         ['Tank', 'IFV', 'Aircraft', 'Static', 'Script'], []),
    ],
    'HELP': [
        ('help', FORUM, 'Ask here: mod version, what you want to do, what happens instead.',
         ['Sights', 'Missiles', 'Machine guns', 'ERA', 'Mounts', 'Scripts', 'Install', 'Solved'], []),
        ('bug-reports', FORUM, None,
         ['Crash', 'Visual', 'Balance', 'Compatibility', 'Need info', 'Confirmed', 'Fixed'], []),
        ('suggestions', FORUM, 'One idea per post.', ['Planned', 'Done', 'Declined'], []),
        ('scripting', TEXT, 'Luacuit, Cimulink, CC: Tweaked', [], []),
    ],
    'RUSSIAN': [
        ('ru-общий', TEXT, 'Общение на русском', [], []),
        ('ru-помощь', FORUM, 'Вопросы и ошибки: версия мода, что случилось, как повторить, файл logs/latest.log.',
         ['Прицелы', 'Ракеты', 'Пулемёты', 'ДЗ', 'Крепления', 'Скрипты', 'Установка', 'Ошибка', 'Вылет', 'Решено', 'Подтверждено', 'Исправлено'], []),
    ],
    'TEAM': [
        ('testing', TEXT, 'Builds before a release', [], ['Moderator', 'Tester']),
        ('mod-log', TEXT, 'AutoMod log', [], ['Moderator']),
    ],
}
READ_ONLY = {'rules', 'start-here', 'dev-updates'}
SLOW = {'showcase': 30}
# channel: heading of its text in docs/discord.md
MESSAGES = {'rules': '`rules`', 'start-here': '`start-here`', 'ru-общий': '`ru-общий`'}


def doc_text(heading):
    doc = (ROOT / 'docs/discord.md').read_text('utf-8').replace('\r\n', '\n')
    return re.search(r'### [^\n]*' + re.escape(heading) + r'[^\n]*\n+```markdown\n(.*?)\n```', doc, re.S)[1]


def step(text, action):
    """Prints a change; does it with --apply. Returns the answer, None without."""
    print(('+ ' if APPLY else '  would: ') + text)
    return action() if APPLY else None


def roles(gid, owner):
    have = {r['name']: r for r in call('GET', f'/guilds/{gid}/roles')}
    everyone = have['@everyone']
    allowed = int(everyone['permissions'])
    if allowed & MENTION_EVERYONE:
        step('@everyone: no @everyone and @here', lambda: call('PATCH', f'/guilds/{gid}/roles/{gid}', {'permissions': str(allowed & ~MENTION_EVERYONE)}))
    # of roles made one after another Discord keeps the first on top
    ids = {}
    for name, (permissions, color, hoist) in ROLES.items():
        if name not in have:
            made = step(f'role {name}', lambda: call('POST', f'/guilds/{gid}/roles', {
                'name': name, 'permissions': str(permissions), 'color': color, 'hoist': hoist, 'mentionable': False}))
            have[name] = made or {'id': '0'}
        ids[name] = have[name]['id']
    if ids['Developer'] == '0' or ids['Developer'] not in call('GET', f'/guilds/{gid}/members/{owner}')['roles']:
        step('role Developer for the owner', lambda: call('PUT', f'/guilds/{gid}/members/{owner}/roles/{ids["Developer"]}'))
    return ids


def overwrites(gid, ids, name, seen_by):
    if seen_by:
        return [{'id': gid, 'type': 0, 'deny': str(VIEW)}] + [{'id': ids[r], 'type': 0, 'allow': str(VIEW)} for r in seen_by]
    return [{'id': gid, 'type': 0, 'deny': str(WRITE)}] if name in READ_ONLY else []


def channels(guild, ids):
    gid = guild['id']
    have = {}
    for c in call('GET', f'/guilds/{gid}/channels'):
        have.setdefault((c['type'] == CATEGORY, c['name'].lower()), c)
    known = {(True, s.lower()) for s in CHANNELS} | {(False, c[0]) for l in CHANNELS.values() for c in l}
    for (category, name), c in have.items():
        if (category, name) not in known:
            print(f"  stays as it is: {'section' if category else 'channel'} {c['name']}")

    def section(name):
        key = (True, name.lower())
        if key not in have:
            hidden = overwrites(gid, ids, name, ['Moderator', 'Tester']) if name == 'TEAM' else []
            have[key] = step(f'section {name}', lambda: call('POST', f'/guilds/{gid}/channels', {
                'name': name, 'type': CATEGORY, 'permission_overwrites': hidden})) or {'id': '0'}
        return have[key]['id']

    def channel(parent, spec):
        name, kind, topic, tags, seen_by = spec
        data = {'name': name, 'type': kind, 'topic': topic or doc_text('`bug-reports`'), 'parent_id': parent,
                'permission_overwrites': overwrites(gid, ids, name, seen_by), 'rate_limit_per_user': SLOW.get(name, 0)}
        if kind == FORUM:
            data['available_tags'] = [{'name': t, 'moderated': t in STAFF_TAGS} for t in tags]
        old = have.get((False, name))
        if old is None:
            note = (', read only' if name in READ_ONLY else '') + (', for ' + ' and '.join(seen_by) if seen_by else '') + (', tags: ' + ', '.join(tags) if tags else '')
            have[(False, name)] = step(f'  #{name} ({KIND[kind]}{note})', lambda: call('POST', f'/guilds/{gid}/channels', data)) or {'id': '0'}
        elif kind == FORUM and (missing := [t for t in data['available_tags'] if t['name'] not in {o['name'] for o in old['available_tags']}]):
            step(f"  #{name}: tags {', '.join(t['name'] for t in missing)}", lambda: call('PATCH', f"/channels/{old['id']}", {'available_tags': old['available_tags'] + missing}))
        elif old['type'] == kind and old.get('parent_id') != parent:
            step(f'  #{name} is there already, moves to its section', lambda: call('PATCH', f"/channels/{old['id']}", {'parent_id': parent, 'topic': data['topic']}))

    parents = {s: section(s) for s in CHANNELS}
    everything = [(parents[s], spec) for s, specs in CHANNELS.items() for spec in specs]
    # forums and announcements need a community server, which needs its rules and log channels first
    for parent, spec in everything:
        if spec[1] == TEXT:
            channel(parent, spec)
    settings = {}
    if 'COMMUNITY' not in guild['features']:
        settings = {'features': guild['features'] + ['COMMUNITY'], 'rules_channel_id': have[(False, 'rules')]['id'],
                    'public_updates_channel_id': have[(False, 'mod-log')]['id'], 'explicit_content_filter': 2}
    if guild['verification_level'] < 2:
        settings['verification_level'] = 2
    if guild['default_message_notifications'] != 1:
        settings['default_message_notifications'] = 1
    if settings:
        step('server: community mode, medium verification, media filter, notifications for mentions only', lambda: call('PATCH', f'/guilds/{gid}', settings))
    for parent, spec in everything:
        if spec[1] != TEXT:
            channel(parent, spec)
    if APPLY:
        call('PATCH', f'/guilds/{gid}/channels', [{'id': have[(False, spec[0])]['id'], 'position': i} for i, (_, spec) in enumerate(everything)])
    return {name: c['id'] for (category, name), c in have.items() if not category}


def texts(channel_ids, bot):
    for name, heading in MESSAGES.items():
        cid = channel_ids[name]
        if cid != '0' and any(m['author']['id'] == bot for m in call('GET', f'/channels/{cid}/messages?limit=50')):
            continue
        text = re.sub(r'#([\w-]+)', lambda m: f'<#{channel_ids[m[1]]}>' if m[1] in channel_ids else m[0], doc_text(heading))

        def post():
            message = call('POST', f'/channels/{cid}/messages', {'content': text, 'allowed_mentions': {'parse': []}})
            if name not in READ_ONLY:
                call('PUT', f"/channels/{cid}/pins/{message['id']}")
        step(f'text in #{name} ({len(text)} characters)' + ('' if name in READ_ONLY else ', pinned'), post)


def automod(gid, ids, log):
    have = {r['name'] for r in call('GET', f'/guilds/{gid}/auto-moderation/rules')}
    rules = {
        'Spam': (3, {}),
        'Mass mentions': (5, {'mention_total_limit': 5}),
        'Invites': (1, {'keyword_filter': ['*discord.gg/*', '*discord.com/invite/*', '*discordapp.com/invite/*']}),
    }
    for name, (trigger, meta) in rules.items():
        if name not in have:
            step(f'AutoMod: {name}, blocked and logged in #mod-log', lambda: call('POST', f'/guilds/{gid}/auto-moderation/rules', {
                'name': name, 'event_type': 1, 'trigger_type': trigger, 'trigger_metadata': meta, 'enabled': True,
                'actions': [{'type': 1}, {'type': 2, 'metadata': {'channel_id': log}}], 'exempt_roles': [ids['Moderator']]}))


def onboarding(gid, ids, channel_ids):
    if call('GET', f'/guilds/{gid}/onboarding')['enabled']:
        return
    public = [channel_ids[c[0]] for specs in CHANNELS.values() for c in specs if not c[4]]
    step('onboarding: every public channel, and a question that gives the role Dev Ping', lambda: call('PUT', f'/guilds/{gid}/onboarding', {
        'enabled': True, 'mode': 0, 'default_channel_ids': public, 'prompts': [{
            'id': '0', 'type': 0, 'title': 'Ping you about every new version?', 'single_select': True, 'required': False, 'in_onboarding': True,
            'options': [{'title': 'Yes, tell me about updates', 'description': 'Gives the role Dev Ping', 'channel_ids': [], 'role_ids': [ids['Dev Ping']]}]}]}))


def main():
    guild = find_guild(ARGS.guild)
    bot = call('GET', '/users/@me')
    gid = guild['id']
    print(f"Server: {guild['name']}, bot: {bot['username']}" + ('' if APPLY else ' (nothing is changed)'))
    if not guild['icon']:
        logo = base64.b64encode((ROOT / 'src/main/resources/modernarsenal_logo.png').read_bytes()).decode()
        step('server icon: the logo of the mod', lambda: call('PATCH', f'/guilds/{gid}', {'icon': 'data:image/png;base64,' + logo}))
    ids = roles(gid, guild['owner_id'])
    channel_ids = channels(guild, ids)
    texts(channel_ids, bot['id'])
    automod(gid, ids, channel_ids['mod-log'])
    onboarding(gid, ids, channel_ids)
    invites = [i for i in call('GET', f'/guilds/{gid}/invites') if i['max_age'] == 0 and i['channel']['id'] == channel_ids['start-here']]
    if invites:
        print('Invite: https://discord.gg/' + invites[0]['code'])
    else:
        made = step('permanent invite to #start-here', lambda: call('POST', f"/channels/{channel_ids['start-here']}/invites", {'max_age': 0, 'max_uses': 0}))
        if made:
            print('Invite: https://discord.gg/' + made['code'])


parser = argparse.ArgumentParser()
parser.add_argument('--guild', default='')
parser.add_argument('--apply', action='store_true')
ARGS = parser.parse_args()
APPLY = ARGS.apply
sys.stdout.reconfigure(encoding='utf-8')
main()
