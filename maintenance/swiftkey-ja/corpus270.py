#!/usr/bin/env python3
"""Build 100,000 paired synthetic sentences and learn from all 1,000,000 inputs.

Only train.keys goes to the menu generator. The smaller train.ref is paired
with those menus by the ranker. All spelling and continuation counts below
come from the full training split. No test sentence is a training source.
"""
import argparse
from collections import Counter, defaultdict
from itertools import product
from pathlib import Path
from random import Random
import json
import re
import cases269 as cases
from synth import ROWS, token, pair, forms, prefixes

SEED = 2170451
N = 100000
# Additional subject, place, person, source, instrument and object frames.
# Each line pairs arguments with verbs. ! marks ichidan, * involuntary frames.
MORE = """
対話 と 友達/ともだち 家族/かぞく 先輩/せんぱい 同僚/どうりょう 上司/じょうし 後輩/こうはい 先生/せんせい みんな
 話す/はなす 相談する/そうだんする 会う/あう 打ち合わせる/うちあわせる!
待合 と 友人/ゆうじん 彼/かれ 彼女/かのじょ 仲間/なかま 姉/あね 兄/あに 妹/いもうと 弟/おとうと
 待ち合わせる/まちあわせる! 合流する/ごうりゅうする 出かける/でかける! 一緒に行く/いっしょにいく
依頼 に 受付/うけつけ 担当者/たんとうしゃ 店員/てんいん 係の人/かかりのひと 先生/せんせい 先輩/せんぱい 上司/じょうし 友達/ともだち
 聞く/きく 頼む/たのむ 相談する/そうだんする 連絡する/れんらくする
連携 から 会社/かいしゃ 自宅/じたく 駅前/えきまえ 事務所/じむしょ 空港/くうこう 家/いえ 会場/かいじょう ホテル/ほてる
 電話する/でんわする 連絡する/れんらくする 出発する/しゅっぱつする 戻る/もどる
帰宅 へ 家/いえ 実家/じっか 自宅/じたく 職場/しょくば 会社/かいしゃ 部屋/へや 故郷/ふるさと 地元/じもと
 帰る/かえる 戻る/もどる 向かう/むかう 荷物を送る/にもつをおくる
決済 で 現金/げんきん カード/かーど ポイント/ぽいんと 商品券/しょうひんけん 電子マネー/でんしまねー スマホ/すまほ 外貨/がいか 金券/きんけん
 払う/はらう 支払う/しはらう 会計する/かいけいする 精算する/せいさんする
道路 で 交差点/こうさてん 信号/しんごう 角/かど 橋の手前/はしのてまえ 駅前/えきまえ バス停/ばすてい 入口/いりぐち 出口/でぐち
 止まる/とまる 曲がる/まがる 車を止める/くるまをとめる! 待ち合わせる/まちあわせる!
通勤 で 電車/でんしゃ 車/くるま 自転車/じてんしゃ バイク/ばいく バス/ばす 地下鉄/ちかてつ タクシー/たくしー 新幹線/しんかんせん
 帰る/かえる 行く/いく 移動する/いどうする 通う/かよう
保管 に 鞄/かばん 袋/ふくろ 箱/はこ 引き出し/ひきだし ロッカー/ろっかー 棚/たな 机の中/つくえのなか バッグ/ばっぐ
 入れる/いれる! しまう 保管する/ほかんする 戻す/もどす
発送 を 荷物/にもつ 商品/しょうひん 書類/しょるい 小包/こづつみ 注文の品/ちゅうもんのしな プレゼント/ぷれぜんと 送り物/おくりもの 本/ほん
 送る/おくる 届ける/とどける! 受け取る/うけとる 発送する/はっそうする
提出 を 申請書/しんせいしょ 書類/しょるい 課題/かだい レポート/れぽーと 宿題/しゅくだい 契約書/けいやくしょ 原稿/げんこう 資料/しりょう
 提出する/ていしゅつする 仕上げる/しあげる! 書き直す/かきなおす 見直す/みなおす
日用品 を 洗剤/せんざい 石鹸/せっけん 歯ブラシ/はぶらし ティッシュ/てぃっしゅ 電池/でんち ゴミ袋/ごみぶくろ マスク/ますく タオル/たおる
 買いに行く/かいにいく 買っておく/かっておく 補充する/ほじゅうする 用意する/よういする
家電 を 照明/しょうめい 電灯/でんとう テレビ/てれび エアコン/えあこん 暖房/だんぼう 冷房/れいぼう ライト/らいと ラジオ/らじお
 つける! 消す/けす 買い替える/かいかえる! 修理する/しゅうりする
録画 を 映画/えいが ドラマ/どらま アニメ/あにめ 番組/ばんぐみ 試合/しあい 中継/ちゅうけい 特番/とくばん 映像/えいぞう
 観る/みる! 録画する/ろくがする 楽しむ/たのしむ もう一度観る/もういちどみる!
旅先 に 海/うみ 山/やま 温泉/おんせん 観光地/かんこうち 動物園/どうぶつえん 水族館/すいぞくかん 遊園地/ゆうえんち 美術館/びじゅつかん
 遊びに行く/あそびにいく 出かける/でかける! 寄る/よる 行ってみる/いってみる!
手配 を 出張/しゅっちょう 旅行/りょこう 打ち合わせ/うちあわせ 会議/かいぎ 予約/よやく 面接/めんせつ 外出/がいしゅつ 食事会/しょくじかい
 延期する/えんきする 取り消す/とりけす キャンセルする/きゃんせるする 来週にする/らいしゅうにする
記録 を 名前/なまえ 住所/じゅうしょ 電話番号/でんわばんごう 番号/ばんごう 金額/きんがく 内容/ないよう 日時/にちじ 連絡先/れんらくさき
 書く/かく メモする/めもする 記録する/きろくする 入力する/にゅうりょくする
再利用 を 記事/きじ 文章/ぶんしょう 画像/がぞう 連絡先/れんらくさき 写真/しゃしん 動画/どうが データ/でーた ファイル/ふぁいる
 コピーする/こぴーする 共有する/きょうゆうする 削除する/さくじょする 転送する/てんそうする
確認 は サイズ/さいず 値段/ねだん 費用/ひよう 場所/ばしょ 料金/りょうきん 予算/よさん 人数/にんずう 時間/じかん
 確認する/かくにんする 調べる/しらべる! 聞く/きく 伝える/つたえる!
飲食 で お店/おみせ 食堂/しょくどう レストラン/れすとらん カフェ/かふぇ 家/いえ ここ ホテル/ほてる 駅前/えきまえ
 食べる/たべる! 食事する/しょくじする お茶を飲む/おちゃをのむ 昼にする/ひるにする
集会* が 授業/じゅぎょう 会議/かいぎ 試合/しあい イベント/いべんと 仕事/しごと 研修/けんしゅう 公演/こうえん 受付/うけつけ 作業/さぎょう 撮影/さつえい
 始まる/はじまる 終わる/おわる 再開する/さいかいする 続く/つづく
到着* が 荷物/にもつ 手紙/てがみ メール/めーる 返事/へんじ 返信/へんしん はがき 資料/しりょう 商品/しょうひん 案内/あんない 通知/つうち
 届く/とどく 送られる/おくられる! 見つかる/みつかる 確認される/かくにんされる!
変化* が 値段/ねだん 気温/きおん 料金/りょうきん 費用/ひよう 売上/うりあげ 給料/きゅうりょう 点数/てんすう 価格/かかく 評価/ひょうか 温度/おんど
 上がる/あがる 下がる/さがる 変わる/かわる 元に戻る/もとにもどる
相談* が 仕事/しごと 用事/ようじ 予定/よてい 会議/かいぎ 予約/よやく 約束/やくそく 出張/しゅっちょう 面接/めんせつ 試合/しあい 打ち合わせ/うちあわせ
 入る/はいる 決まる/きまる 増える/ふえる! 重なる/かさなる
不具合* が スマホ/すまほ パソコン/ぱそこん 時計/とけい テレビ/てれび カメラ/かめら エアコン/えあこん 自転車/じてんしゃ 車/くるま 冷蔵庫/れいぞうこ 洗濯機/せんたくき
 壊れる/こわれる! 直る/なおる 動く/うごく 止まる/とまる
""".strip().splitlines()

# Productive verb forms available as fallback paths. Priors of one only
# for inflections not observed in the training split.
EXTRA = """
思う/おもう 考える/かんがえる! 知る/しる 分かる/わかる 調べる/しらべる!
調整する/ちょうせいする お願いする/おねがいする 了解する/りょうかいする
教える/おしえる! 覚える/おぼえる! 間違える/まちがえる! 間違う/まちがう
決める/きめる! 迷う/まよう 断る/ことわる 引き受ける/ひきうける!
読む/よむ 眺める/ながめる! 撮る/とる 取る/とる 履く/はく 着る/きる!
起きる/おきる! 寝る/ねる! 休む/やすむ 起こす/おこす 遅れる/おくれる!
言う/いう 呼ぶ/よぶ 伝わる/つたわる 使える/つかえる! 働く/はたらく
掛ける/かける! 受ける/うける! 続ける/つづける! 始める/はじめる!
困る/こまる 運ぶ/はこぶ 見つける/みつける! 聞こえる/きこえる!
見える/みえる! 行ける/いける! 探す/さがす
助ける/たすける! 助かる/たすかる 頑張る/がんばる できる! わかる
気をつける/きをつける! 終える/おえる! 気になる/きになる 触る/さわる
変更する/へんこうする 設定する/せっていする 利用する/りようする
入る/はいる 止める/とめる! 過ごす/すごす 遊ぶ/あそぶ 貸す/かす
する なる いる! やる もらう くれる! あげる!
""".split()
FIXED = """
持ってくる/もってくる 持ってきた/もってきた 来る/くる 来ます/きます 来た/きた 来ました/きました 来て/きて 来ない/こない
ある あります あった ありました ない ないです ありません ございます
ありがとう ありがとうございます おはよう おはようございます お疲れ様/おつかれさま
よろしく よろしくお願いします/よろしくおねがいします お願いします/おねがいします
大丈夫/だいじょうぶ 大丈夫です/だいじょうぶです 了解/りょうかい 了解です/りょうかいです
ごめん ごめんなさい すみません またね また明日/またあした そうだね そうです
です でした ですか ですよ だよ だね だった かな かも と思う/とおもう
ている ていた てる てもいい てみる てください てほしい ます ました ません
ますか ましたか ないで ところ つもり 予定/よてい ください ほしい
""".split()


def same_or_one(a, b):
    if a == b:
        return True
    if len(a) < len(b):
        a, b = b, a
    if len(a) > len(b) + 1:
        return False
    i = 0
    while i < len(b) and a[i] == b[i]:
        i += 1
    if len(a) > len(b):
        return a[i+1:] == b[i:]
    return (a[i+1:] == b[i+1:] or
            (a[i:i+2] == b[i:i+2][::-1] and a[i+2:] == b[i+2:]))


def capped_distance(a, b):
    """min(3, unrestricted Damerau-Levenshtein).

    The existing generator supplies a witness costing at most three edits.
    Check every shorter path at the first mismatch. Besides ordinary
    insert/delete/replace/swap, an unrestricted two-edit path can transpose
    across a deleted or inserted symbol. Two overlapping swaps give the
    same rotation as deleting and reinserting one character.
    """
    if a == b:
        return 0
    if abs(len(a)-len(b)) > 2:
        return 3
    if same_or_one(a, b):
        return 1
    i = 0
    while i < min(len(a), len(b)) and a[i] == b[i]:
        i += 1
    a, b = a[i:], b[i:]
    if (same_or_one(a[1:], b) or same_or_one(a, b[1:]) or
            same_or_one(a[1:], b[1:])):
        return 2
    if len(a) >= 2 and len(b) >= 2:
        if a[:2] == b[:2][::-1] and same_or_one(a[2:], b[2:]):
            return 2
        if len(a) < len(b):
            a, b = b, a
        if len(a) == len(b)+1 and a[0] == b[1] and a[2] == b[0] and a[3:] == b[2:]:
            return 2
    return 3


def make_pool(rows, i, rng):
    label, particle, *nouns = rows[2*i].split()
    passive = label.endswith('*')
    domain = label.rstrip('*')
    pool = []
    for plain in rows[2*i+1].split():
        verb = token(plain)[1]
        variants = list(forms(plain))
        if passive:
            variants = [v for j,v in enumerate(variants) if (j < 11 and j != 3) or v[0]=='now']
        for when, v in variants:
            modifiers = list(prefixes(when, verb))
            if passive:
                modifiers = modifiers[:6]
            more = {'future':'今週/こんしゅう 来週/らいしゅう あとで そろそろ',
                    'done':'もう この前/このまえ 先日/せんじつ 今回は/こんかいは',
                    'now':'今は/いまは 最近/さいきん'}[when]
            for pre in modifiers + list(map(token, more.split())):
                for noun in nouns:
                    # Prefer the intentional watching sense for movies.
                    if domain == '映像' and noun.startswith('映画/') and verb == '見る':
                        continue
                    if domain == '音楽' and noun == '録音/ろくおん' and verb == '録音する':
                        continue
                    parts = pre, token(noun), token(particle), v
                    y, s = pair(*parts)
                    if 5 <= len(y) <= 24:
                        pool.append((rng.random()/(3 if not pre[0] else 1), y, s, parts))
    pool.sort()
    return domain, pool


def sentences(excluded):
    avoid, blocked = set(), set()
    for name in excluded:
        for row in Path(name).read_text(encoding='utf-8-sig').splitlines():
            _, y, s = row.split('\t')
            avoid.add(cases.romaji(y.strip()))
            blocked.add(s.strip())
    rows = ROWS + MORE
    assert len(rows) == 100
    selected, lex, seen, surfaces = [], Counter(), set(), set()
    rng = Random(SEED)
    for d in range(50):
        domain, pool = make_pool(rows, d, rng)
        start = len(selected)
        for _, y, s, parts in pool:
            assert re.fullmatch('[ぁ-ゖー]+', y), (y,s)
            keys = cases.romaji(y)
            if not 10 <= len(keys) <= 36 or keys in seen or keys in avoid or s in surfaces or s in blocked:
                continue
            selected.append((domain, y, s, keys))
            lex.update(p for p in parts if p[0])
            seen.add(keys)
            surfaces.add(s)
            if len(selected)-start == 2000:
                break
        assert len(selected)-start == 2000, (domain, len(selected)-start)
    assert len(seen) == len(surfaces) == len(selected) == N
    assert not seen & avoid and not blocked & surfaces
    for v in EXTRA + ' '.join(rows[1::2]).split():
        for _, entry in forms(v):
            lex.setdefault(entry,1)
    for entry in FIXED:
        lex.setdefault(token(entry),1)
    # Interleave domains so a multiple of 500 sample rows covers all equally.
    for start in range(0,N,2000):
        block = selected[start:start+2000]
        rng.shuffle(block)
        selected[start:start+2000] = block
    order = list(range(50))
    schedule = []
    for j in range(2000):
        rng.shuffle(order)
        schedule.extend(selected[2000*d+j] for d in order)
    return schedule, lex


def tri(s):
    t = '  ' + s
    return [t[i:i+3] for i in range(len(s))]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--sample', type=int, default=10000,
                        help='rows for JVM menus, must be a multiple of ten')
    parser.add_argument('--exclude', nargs='*', default=[])
    args = parser.parse_args()
    assert 0 < args.sample <= N*10 and args.sample % 10 == 0
    data, lex = sentences(args.exclude)
    print('training only: synthetic sentences=100000 unique readings=100000 domains=50',
          'excluded files=', len(args.exclude), flush=True)
    gram, wrong, ends, stop, audit, counts = [Counter() for _ in range(6)]
    follow = defaultdict(Counter)
    # The slow unrestricted reference implementation still runs on all
    # small binary strings and on a deterministic sample of real mutations.
    reference = cases.distance
    test = [''.join(chars) for n in range(6) for chars in product('ab',repeat=n)]
    for a in test:
        for b in test:
            assert min(3,reference(a,b)) == capped_distance(a,b)
    cases.distance = capped_distance
    with (open('train.tsv','w',encoding='utf-8') as src,
          open('million.ref','w',encoding='utf-8') as all_rows,
          open('train.ref','w',encoding='utf-8') as ref,
          open('train.keys','w',encoding='ascii') as keys_out):
        for i,(domain, y, target, keys) in enumerate(data):
            src.write(f'{domain}\t{y}\t{target}\n')
            inputs = cases.cases(keys, i + SEED, audit)
            if i % 200 == 0:
                assert [reference(keys,s) for s in inputs] == [0,1,1,1,1,2,3,1,2,3]
            clean = tri(keys)
            grams = set(clean)
            # Every training condition has the same complete teacher.
            for t,f in Counter(clean).items():
                gram[t] += 10*f
            for k in (1,2,3):
                ends[keys[-k:]] += 10
            for kind,raw in enumerate(inputs):
                row = f'{kind}\t{raw}\t{keys}\t{target}\n'
                all_rows.write(row)
                if i < args.sample//10:
                    ref.write(row)
                    keys_out.write(raw+'\n')
                counts[kind] += 1
                if 1 <= kind <= 6:
                    wrong.update(set(tri(raw))-grams)
                elif kind == 0:
                    for k in range(1,6):
                        stop[raw[-k:]] += 1
                else:
                    withheld = keys[len(raw):]
                    assert len(withheld)==kind-6 and raw+withheld==keys
                    for k in range(1,6):
                        follow[raw[-k:]][withheld] += 1
    cases.distance = reference
    assert [counts[i] for i in range(10)] == [N]*10
    assert sum(stop.values()) == 5*N
    assert sum(sum(c.values()) for c in follow.values()) == 15*N
    # Balance three partial rows against one stop row per sentence. Retain
    # competing continuation labels, including those sharing a full prefix.
    soft = {k:round((stop[k]+2)/(stop[k]+sum(follow.get(k,{}).values())/3+4),6)
            for k in stop.keys() | follow.keys()}
    lexical = sorted((cases.romaji(y),y,s,f) for (y,s),f in lex.items())
    stats = dict(gram=gram,wrong=wrong,ends=ends,stop=stop,next=follow,
                 soft=soft,lex=lexical,counts=counts)
    Path('stats270.json').write_text(json.dumps(stats,ensure_ascii=False,sort_keys=True),
                                     encoding='utf-8')
    print('verified training rows',sum(counts.values()),'per condition',dict(counts),
          'JVM menu sample',args.sample,'lexical entries',len(lexical),
          'continuation contexts',len(follow),'separate DP cross-checks',5000,
          sorted(audit.items()),flush=True)


if __name__ == '__main__':
    main()
