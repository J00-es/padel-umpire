import { randomBytes } from 'node:crypto';
const key = (code)=>'pp:comp:event:' + code;
const mine = (uid)=>'pp:comp:mine:' + uid;
const BOARD = 'pp:comp:elo';
const ID = /^[a-z0-9]{12}$/;
const DEUCE = [
    'ADVANTAGE',
    'GOLDEN_POINT',
    'STAR_POINT'
];
const text = (value, max = 40)=>String(value ?? '').replace(/[\x00-\x1f\x7f]/g, ' ').trim().slice(0, max);
const members = (e)=>e.teams.flat().filter((x)=>!!x);
const players = (e, g)=>[
        ...e.teams[g.a],
        ...e.teams[g.b]
    ].filter((x)=>!!x);
const roundGames = (teams, round)=>teams.filter((_, i)=>i % 2 === 0).map((a, i)=>({
            id: round + '-' + i,
            round,
            a,
            b: teams[2 * i + 1],
            confirmed: []
        }));
export function winnerOf(score, bestOf) {
    if (!Array.isArray(score) || ![
        1,
        3,
        5
    ].includes(bestOf) || score.length > bestOf) return null;
    let a = 0, b = 0;
    const need = (bestOf + 1) / 2;
    for (const pair of score){
        if (a === need || b === need || !Array.isArray(pair) || pair.length !== 2 || !pair.every((n)=>Number.isInteger(n) && n >= 0 && n <= 7)) return null;
        const [x, y] = pair, hi = Math.max(x, y), lo = Math.min(x, y);
        if (!(hi === 6 && lo <= 4 || hi === 7 && (lo === 5 || lo === 6))) return null;
        if (x > y) a++;
        else b++;
    }
    return a === need ? 0 : b === need ? 1 : null;
}
const CAS = `
local old = redis.call('GET', KEYS[1])
if ARGV[1] == '' then
  if old then return 0 end
elseif old ~= ARGV[1] then return 0 end
local changes = cjson.decode(ARGV[3])
local rating = cjson.decode(ARGV[4])
if #rating == 4 then
  for i=1,4 do
    if redis.call('EXISTS','pp:u:'..rating[i]) == 0 then return -1 end
  end
  local r = {}
  for i=1,4 do r[i] = tonumber(redis.call('ZSCORE',KEYS[2],rating[i]) or '1500') end
  local expected = 1/(1+10^(((r[3]+r[4])-(r[1]+r[2]))/800))
  local d = math.floor(32*(tonumber(ARGV[5])-expected)+0.5)
  for i=1,4 do
    local next = r[i] + (i<=2 and d or -d)
    redis.call('ZADD',KEYS[2],next,rating[i])
    redis.call('HINCRBY','pp:comp:played',rating[i],1)
  end
end
redis.call('SET',KEYS[1],ARGV[2])
for i=1,#changes do
  local c=changes[i]
  if c[1]=='add' then redis.call('ZADD','pp:comp:mine:'..c[2],ARGV[6],ARGV[7])
  else redis.call('ZREM','pp:comp:mine:'..c[2],ARGV[7]) end
end
return 1
`;
export async function competition(op, uid, b, d) {
    const { redis, getUsers, fail } = d;
    const present = async (e)=>({
            event: e,
            users: await getUsers([
                ...members(e),
                e.owner
            ])
        });
    const save = async (e, raw, changes = [], rating = [], win = 0)=>{
        const ok = await redis([
            'EVAL',
            CAS,
            2,
            key(e.code),
            BOARD,
            raw,
            JSON.stringify(e),
            JSON.stringify(changes),
            JSON.stringify(rating),
            win,
            Date.now(),
            e.code
        ]);
        if (Number(ok) !== 1) fail(Number(ok) === -1 ? 'player_deleted' : 'competition_conflict', 409);
        return present(e);
    };
    if (op === 'competition:list') {
        const ids = await redis([
            'ZREVRANGE',
            mine(uid),
            0,
            49
        ]);
        const rows = ids.length ? await redis([
            'MGET',
            ...ids.map(key)
        ]) : [];
        return {
            events: rows.filter(Boolean).map((r)=>JSON.parse(r))
        };
    }
    if (op === 'competition:rank') {
        const rows = await redis([
            'ZREVRANGE',
            BOARD,
            0,
            99,
            'WITHSCORES'
        ]);
        const ids = rows.filter((_, i)=>i % 2 === 0);
        const users = await getUsers(ids);
        const counts = ids.length ? await redis([
            'HMGET',
            'pp:comp:played',
            ...ids
        ]) : [];
        return {
            rankings: ids.map((id, i)=>({
                    player: users[id],
                    elo: Number(rows[i * 2 + 1]),
                    played: Number(counts[i] || 0)
                })).filter((x)=>x.player)
        };
    }
    if (op === 'competition:create') {
        const tournament = b.kind === 'tournament';
        const size = tournament ? Number(b.size) : 2;
        if (!(tournament ? [
            4,
            8,
            16
        ].includes(size) : size === 2)) fail('invalid_size');
        const bestOf = Number(b.bestOf);
        if (![
            1,
            3,
            5
        ].includes(bestOf) || !DEUCE.includes(b.deuce)) fail('invalid_rules');
        const code = randomBytes(6).toString('hex');
        const teams = Array.from({
            length: size
        }, ()=>[
                null,
                null
            ]);
        teams[0][0] = uid;
        const e = {
            code,
            owner: uid,
            title: text(b.title) || (tournament ? 'PadelPop tournament' : 'PadelPop match'),
            kind: tournament ? 'tournament' : 'match',
            competitive: b.competitive === true,
            bestOf,
            deuce: b.deuce,
            teams,
            names: teams.map((_, i)=>tournament ? 'Team ' + (i + 1) : i === 0 ? 'Red' : 'Blue'),
            games: [],
            state: 'open',
            at: Date.now()
        };
        return save(e, '', [
            [
                'add',
                uid
            ]
        ]);
    }
    const code = String(b.code ?? '').toLowerCase();
    if (!ID.test(code)) fail('invalid_code');
    const raw = await redis([
        'GET',
        key(code)
    ]);
    if (!raw) return fail('competition_missing', 404);
    const e = JSON.parse(raw);
    const owner = e.owner === uid, member = members(e).includes(uid);
    if (!member && !owner && e.state !== 'open') fail('not_participant', 403);
    if (op === 'competition:get') return present(e);
    if (op === 'competition:join') {
        if (e.state !== 'open') fail('competition_started', 409);
        const t = Number(b.team), s = Number(b.slot);
        if (!Number.isInteger(t) || !e.teams[t] || ![
            0,
            1
        ].includes(s) || e.teams[t][s] && e.teams[t][s] !== uid) fail('slot_taken', 409);
        for (const team of e.teams)for(let i = 0; i < 2; i++)if (team[i] === uid) team[i] = null;
        e.teams[t][s] = uid;
        return save(e, raw, [
            [
                'add',
                uid
            ]
        ]);
    }
    if (!member && !owner) fail('not_participant', 403);
    if (op === 'competition:leave') {
        if (owner || e.state !== 'open') fail('cannot_leave');
        for (const team of e.teams)for(let i = 0; i < 2; i++)if (team[i] === uid) team[i] = null;
        return save(e, raw, [
            [
                'remove',
                uid
            ]
        ]);
    }
    if (op === 'competition:remove') {
        const t = Number(b.team), slot = Number(b.slot);
        if (!owner || e.state !== 'open' || !Number.isInteger(t) || !e.teams[t] || ![
            0,
            1
        ].includes(slot)) fail('not_allowed', 403);
        const id = e.teams[t][slot];
        if (!id || id === uid) return fail('not_allowed', 403);
        e.teams[t][slot] = null;
        return save(e, raw, [
            [
                'remove',
                id
            ]
        ]);
    }
    if (op === 'competition:team') {
        const t = Number(b.team);
        if (e.state !== 'open' || !Number.isInteger(t) || !e.teams[t] || !owner && !e.teams[t].includes(uid)) fail('not_allowed', 403);
        e.names[t] = text(b.name) || 'Team ' + (t + 1);
        return save(e, raw);
    }
    if (op === 'competition:cancel') {
        if (!owner || ![
            'open',
            'playing'
        ].includes(e.state)) fail('not_allowed', 403);
        e.state = 'cancelled';
        return save(e, raw);
    }
    if (op === 'competition:start') {
        if (!owner || e.state !== 'open' || members(e).length !== e.teams.length * 2) fail('not_ready');
        const users = await getUsers(members(e));
        if (Object.keys(users).length !== e.teams.length * 2) fail('player_deleted');
        e.games = roundGames(e.teams.map((_, i)=>i), 1);
        e.state = 'playing';
        return save(e, raw);
    }
    if (op !== 'competition:result' && op !== 'competition:confirm') fail('op');
    const g = e.games.find((g)=>g.id === String(b.game));
    if (!g || e.state !== 'playing' || g.winner !== undefined) return fail('match_finished', 409);
    const ids = players(e, g);
    if (!ids.includes(uid)) fail('not_participant', 403);
    if (op === 'competition:result') {
        const win = winnerOf(b.score, e.bestOf);
        if (win === null) fail('invalid_score');
        if (g.score && JSON.stringify(g.score) === JSON.stringify(b.score)) {
            if (!g.confirmed.includes(uid)) g.confirmed.push(uid);
        } else {
            g.score = b.score;
            g.confirmed = [
                uid
            ];
        }
    } else {
        if (!g.score || JSON.stringify(g.score) !== JSON.stringify(b.score)) fail('competition_conflict', 409);
        if (!g.confirmed.includes(uid)) g.confirmed.push(uid);
    }
    if (g.confirmed.length !== 4) return save(e, raw);
    const win = winnerOf(g.score, e.bestOf);
    if (win === null) return fail('invalid_score');
    g.winner = win === 0 ? g.a : g.b;
    const round = e.games.filter((m)=>m.round === g.round);
    if (round.every((m)=>m.winner !== undefined)) {
        if (round.length === 1) {
            e.state = 'done';
            e.champion = g.winner;
        } else e.games.push(...roundGames(round.map((m)=>m.winner), g.round + 1));
    }
    return save(e, raw, [], e.competitive ? ids : [], win === 0 ? 1 : 0);
}
