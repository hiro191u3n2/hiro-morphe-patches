#!/usr/bin/env python3
"""Generate training-only text or its token lexicon. Python 3.9+, no input files."""
import argparse
from collections import Counter
from hashlib import sha256
import re
import sys

# Each verb is compatible with every noun in its own row.
# Surface/reading, omission for kana, ! for ichidan verbs.
ROWS = """
食事 を ご飯/ごはん パン/ぱん おにぎり 弁当/べんとう サンドイッチ/さんどいっち ピザ/ぴざ カレー/かれー おかず
 食べる/たべる! 作る/つくる 買う/かう 用意する/よういする
飲み物 を 水/みず お茶/おちゃ 紅茶/こうちゃ 牛乳/ぎゅうにゅう コーヒー/こーひー ジュース/じゅーす 炭酸水/たんさんすい 麦茶/むぎちゃ
 飲む/のむ 冷やす/ひやす 買う/かう 用意する/よういする
料理 を 玉ねぎ/たまねぎ 大根/だいこん 白菜/はくさい 人参/にんじん ナス/なす じゃがいも キャベツ/きゃべつ かぼちゃ
 切る/きる 煮る/にる! 炒める/いためる! 使う/つかう
片付け を 机/つくえ 棚/たな 部屋/へや 玄関/げんかん 台所/だいどころ 廊下/ろうか 階段/かいだん 庭/にわ
 片付ける/かたづける! 掃除する/そうじする 整理する/せいりする きれいにする
衣類 を シャツ/しゃつ 上着/うわぎ ズボン/ずぼん 靴下/くつした タオル/たおる シーツ/しーつ 毛布/もうふ パジャマ/ぱじゃま
 洗う/あらう 干す/ほす 畳む/たたむ しまう
外出 に 駅/えき 会社/かいしゃ 学校/がっこう 病院/びょういん 図書館/としょかん 銀行/ぎんこう 郵便局/ゆうびんきょく コンビニ/こんびに
 行く/いく 寄る/よる 向かう/むかう 立ち寄る/たちよる
乗り物 に 電車/でんしゃ バス/ばす 地下鉄/ちかてつ タクシー/たくしー 新幹線/しんかんせん 急行/きゅうこう 特急/とっきゅう 快速/かいそく
 乗る/のる 乗り換える/のりかえる! 間に合う/まにあう 乗り遅れる/のりおくれる!
連絡 を 返事/へんじ 返信/へんしん メール/めーる メッセージ/めっせーじ 手紙/てがみ 案内/あんない お礼/おれい 報告/ほうこく
 書く/かく 送る/おくる 読む/よむ 確認する/かくにんする
仕事 を 資料/しりょう 書類/しょるい 見積書/みつもりしょ 企画書/きかくしょ 報告書/ほうこくしょ 地図/ちず 一覧/いちらん 原稿/げんこう
 作る/つくる 直す/なおす 見せる/みせる! 渡す/わたす
買い物 を 靴/くつ 服/ふく かばん 時計/とけい 財布/さいふ 眼鏡/めがね 指輪/ゆびわ 帽子/ぼうし
 選ぶ/えらぶ 探す/さがす 買う/かう 注文する/ちゅうもんする
予定 を 日程/にってい 時間/じかん 日付/ひづけ 場所/ばしょ 予定/よてい 人数/にんずう 会場/かいじょう 順番/じゅんばん
 決める/きめる! 変える/かえる! 確認する/かくにんする 伝える/つたえる!
読書 を 本/ほん 雑誌/ざっし 漫画/まんが 小説/しょうせつ 絵本/えほん 辞書/じしょ 教科書/きょうかしょ 図鑑/ずかん
 読む/よむ 借りる/かりる! 返す/かえす 開く/ひらく
音楽 を 曲/きょく 歌/うた 音楽/おんがく ラジオ/らじお 放送/ほうそう 音声/おんせい 演奏/えんそう 録音/ろくおん
 聴く/きく 流す/ながす 録音する/ろくおんする 再生する/さいせいする
映像 を 映画/えいが 動画/どうが ドラマ/どらま アニメ/あにめ 番組/ばんぐみ ニュース/にゅーす 予告/よこく 配信/はいしん
 見る/みる! 見直す/みなおす 見逃す/みのがす 探す/さがす
写真 を 写真/しゃしん 画像/がぞう 絵/え イラスト/いらすと 記事/きじ 広告/こうこく 作品/さくひん 表紙/ひょうし
 選ぶ/えらぶ 見せる/みせる! 保存する/ほぞんする 載せる/のせる!
操作 を 画面/がめん 設定/せってい ページ/ぺーじ アプリ/あぷり ファイル/ふぁいる 地図/ちず 履歴/りれき 受信箱/じゅしんばこ
 開く/ひらく 閉じる/とじる! 確認する/かくにんする 表示する/ひょうじする
持ち物 を 鍵/かぎ 傘/かさ 切符/きっぷ 荷物/にもつ 携帯/けいたい 充電器/じゅうでんき 免許証/めんきょしょう 手帳/てちょう
 持つ/もつ 忘れる/わすれる! 探す/さがす 持っていく/もっていく
散歩 を 道/みち 橋/はし 通り/とおり 坂道/さかみち 歩道/ほどう 海岸/かいがん 川沿い/かわぞい 参道/さんどう
 歩く/あるく 走る/はしる 通る/とおる 引き返す/ひきかえす
催し に 会議/かいぎ 研修/けんしゅう 試合/しあい 大会/たいかい 説明会/せつめいかい 集まり/あつまり イベント/いべんと 食事会/しょくじかい
 出る/でる! 参加する/さんかする 行く/いく 顔を出す/かおをだす
学習 を 英語/えいご 日本語/にほんご 数学/すうがく 歴史/れきし 科学/かがく 地理/ちり 理科/りか 文法/ぶんぽう
 学ぶ/まなぶ 教える/おしえる! 勉強する/べんきょうする 復習する/ふくしゅうする
園芸 を 花/はな 野菜/やさい 苗/なえ トマト/とまと いちご バラ/ばら ひまわり ハーブ/はーぶ
 植える/うえる! 育てる/そだてる! 買う/かう 選ぶ/えらぶ
台所 を 皿/さら 茶碗/ちゃわん 箸/はし 鍋/なべ コップ/こっぷ グラス/ぐらす ボウル/ぼうる スプーン/すぷーん
 洗う/あらう 拭く/ふく 出す/だす 片付ける/かたづける!
予約 を 宿/やど ホテル/ほてる 店/みせ 会議室/かいぎしつ 席/せき 個室/こしつ 旅館/りょかん レストラン/れすとらん
 予約する/よやくする 探す/さがす 変える/かえる! 押さえる/おさえる!
運動 で 公園/こうえん 体育館/たいいくかん 広場/ひろば 学校/がっこう 外/そと 近所/きんじょ 室内/しつない 運動場/うんどうじょう
 遊ぶ/あそぶ 運動する/うんどうする 練習する/れんしゅうする 体を動かす/からだをうごかす
休憩 で 家/いえ 部屋/へや 宿/やど ここ カフェ/かふぇ 車/くるま 店内/てんない ベンチ/べんち
 休む/やすむ 休憩する/きゅうけいする 待つ/まつ のんびりする
""".strip().splitlines()

def token(raw):
    a = raw.rstrip("!").split("/")
    return a[-1], a[0]


def pair(*pieces):
    return tuple("".join(a[i] for a in pieces) for i in (0, 1))


def forms(raw):
    y, s = token(raw)
    if raw.endswith("!"):
        size, endings = 1, ("", "", "た", "て", "よう")
    elif y.endswith("する"):
        size, endings = 2, ("し", "し", "した", "して", "しよう")
    else:
        size = 1
        endings = {
            "う": ("わ", "い", "った", "って", "おう"),
            "つ": ("た", "ち", "った", "って", "とう"),
            "る": ("ら", "り", "った", "って", "ろう"),
            "く": ("か", "き", "いた", "いて", "こう"),
            "す": ("さ", "し", "した", "して", "そう"),
            "ぶ": ("ば", "び", "んだ", "んで", "ぼう"),
            "む": ("ま", "み", "んだ", "んで", "もう"),
        }[y[-1]]
        if y.endswith("いく"):
            endings = ("か", "き", "った", "って", "こう")
    stem = y[:-size], s[:-size]
    neg, polite, past, te, vol = endings
    future, done = "future", "done"
    yield future, (y, s)
    yield future, pair(stem, token(polite + "ます"))
    yield future, pair(stem, token(neg + "ない"))
    yield future, pair(stem, token(neg + "ないで"))
    yield future, pair(stem, token(polite + "ません"))
    yield done, pair(stem, token(past))
    yield done, pair(stem, token(past + "よ"))
    yield done, pair(stem, token(past + "かな"))
    yield done, pair(stem, token(polite + "ました"))
    yield done, pair(stem, token(polite + "ましたか"))
    yield done, pair(stem, token(neg + "なかった"))
    if s in ("乗り遅れる", "見逃す", "忘れる", "間に合う"):
        return
    for ending in [te, te+"ね", te+"みる", te+"ください", te+"ほしい",
                   vol, vol+"か", polite+"たい", polite+"ますか", y[-size:]+"ね"]:
        yield future, pair(stem, token(ending))
    yield "now", pair(stem, token(te+"る"))
    yield "now", pair(stem, token(te+"います"))


def keys(y):
    # Approximate keyboard length; digraphs consume three keys.
    return sum(1 if c in "あいうえおんっーゃゅょぁぃぅぇぉ" else
               3 if c in "しちつ" else 2 for c in y)


def prefixes(when, verb):
    yield "", ""
    for word in {
        "future": "今日/きょう 明日/あした 今度/こんど また 次は/つぎは",
        "done": "昨日/きのう 今日/きょう さっき 今朝/けさ 先週/せんしゅう",
        "now": "今/いま まだ ずっと 今も/いまも",
    }[when].split():
        yield token(word)
    if verb not in ("乗り遅れる", "見逃す", "忘れる", "間に合う", "待つ", "休む", "休憩する", "のんびりする", "参加する", "遊ぶ", "顔を出す", "行く", "出る", "乗る", "向かう", "寄る", "立ち寄る") and when != "now":
        yield token("先に/さきに")
        yield token("自分で/じぶんで")


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("--lex", action="store_true")
    args = p.parse_args()
    domains = len(ROWS) // 2
    assert len(ROWS) == 50
    used_text, used_sound, chosen = set(), set(), []
    freq = Counter()
    for i in range(domains):
        domain, particle, *nouns = ROWS[2*i].split()
        pool = []
        for plain in ROWS[2*i+1].split():
            verb = token(plain)[1]
            for when, v in forms(plain):
                for pre in prefixes(when, verb):
                    for noun in nouns:
                        parts = (pre, token(noun), token(particle), v)
                        y, s = pair(*parts)
                        assert re.fullmatch("[ぁ-ゖー]+", y), y
                        n = keys(y)
                        if 12 <= n <= 30:
                            # Keep some short bare phrases alongside temporal modifiers.
                            rank = int.from_bytes(sha256((domain + "/" + s).encode()).digest()[:8], "big")
                            pool.append((rank // (3 if not pre[0] else 1), y, s, parts))
        start = len(chosen)
        for _, y, s, parts in sorted(pool):
            if y in used_sound or s in used_text:
                continue
            used_sound.add(y)
            used_text.add(s)
            chosen.append((domain, y, s))
            freq.update(part for part in parts if part[0])
            if len(chosen) == start + 400:
                break
        if len(chosen) != start + 400:
            raise ValueError("Not enough sentences for " + domain)
    assert len(used_sound) == len(used_text) == len(chosen) == 10000
    if args.lex:
        for y, s in sorted(freq):
            print(y, s, freq[y, s], sep="\t")
    else:
        for row in chosen:
            print(*row, sep="\t")


if __name__ == "__main__":
    main()
