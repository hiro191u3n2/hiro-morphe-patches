"""Verify the precise v446-to-v447 DEX scope for both Yahoo widget patch selections."""
from pathlib import Path
from sys import argv


def read(path):
    return dict(line.split('\t') for line in Path(path).read_text().splitlines())


def compare(before, after):
    a, b = read(before), read(after)
    face = 'Lapp/hiro/yahooweather/card/WeatherCard$Face;->'
    changed = {
        face + 'header(FFFFLjava/lang/String;ZLjava/lang/String;Landroid/graphics/drawable/Drawable;)V',
        face + 'draw(FFLjava/lang/String;ZLjava/lang/String;Landroid/graphics/drawable/Drawable;Ljava/lang/Integer;)V',
    }
    removed = {face + name + '(FFFFILjava/lang/Integer;)V' for name in ('grid', 'metric')}
    added = {
        face + 'grid(FFFFILjava/lang/Integer;F)V',
        face + 'metric(FFFFILjava/lang/Integer;FF)V',
        face + 'detailScaleToWidth(Ljava/lang/String;FFF)F',
    }
    assert a.keys() - b.keys() == removed, (a.keys() - b.keys()) ^ removed
    assert b.keys() - a.keys() == added, (b.keys() - a.keys()) ^ added
    differences = {name for name in a.keys() & b.keys() if a[name] != b[name]}
    assert differences == changed, differences ^ changed
    print(f'{len(a)-len(changed)-len(removed):,} existing records match. Header, draw, grid and metric changed; one width-fitting helper added.')
    return {key:(a.get(key), b.get(key)) for key in changed | added | removed}


assert compare(argv[1], argv[2]) == compare(argv[3], argv[4])
