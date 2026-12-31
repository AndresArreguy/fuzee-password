//! Generador de contraseñas: reparte las letras de una palabra base, algunas
//! disfrazadas, entre caracteres al azar.

use unicode_normalization::UnicodeNormalization;

#[cfg(target_os = "android")]
mod android;

pub const MIN_LEN: usize = 8;
pub const MAX_LEN: usize = 40;

const LOWER: &[u8] = b"abcdefghijklmnopqrstuvwxyz";
const UPPER: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ";
const DIGITS: &[u8] = b"0123456789";
const SYMBOLS: &[u8] = b"!#$%&*+?@=";

#[derive(Debug)]
pub struct Password {
    pub text: String,
    /// Por cada carácter, si viene de la palabra base.
    pub from_word: Vec<bool>,
    /// Letras utilizables de la palabra, entren o no.
    pub word_len: usize,
    /// Bits de azar. La palabra no suma: se da por adivinable.
    pub bits: u32,
}

/// Índice uniforme en `0..n`, tomado del generador seguro del sistema.
fn random_index(n: usize) -> usize {
    assert!((1..=256).contains(&n));
    // Descarta el tramo final incompleto para no favorecer a los primeros.
    let limit = 256 / n * n;
    loop {
        let mut byte = [0u8];
        getrandom::fill(&mut byte).expect("el sistema no entregó números al azar");
        let value = usize::from(byte[0]);
        if value < limit {
            return value % n;
        }
    }
}

fn pick(set: &[u8]) -> u8 {
    set[random_index(set.len())]
}

/// Quita acentos, espacios y todo lo que no sea letra o número ASCII.
fn clean(word: &str) -> Vec<u8> {
    word.nfd()
        .filter(char::is_ascii_alphanumeric)
        .map(|c| c.to_ascii_lowercase() as u8)
        .collect()
}

/// La palabra ocupa como máximo el 40 % de la contraseña.
fn word_room(len: usize) -> usize {
    len * 2 / 5
}

fn lookalikes(letter: u8, symbols: bool) -> &'static [u8] {
    match (letter, symbols) {
        (b'a', true) => b"4@",
        (b'a', false) => b"4",
        (b'e', _) => b"3",
        (b'i', true) => b"1!",
        (b'i', false) => b"1",
        (b'o', _) => b"0",
        (b's', true) => b"5$",
        (b's', false) => b"5",
        (b't', true) => b"7+",
        (b't', false) => b"7",
        _ => b"",
    }
}

fn fuzz(letter: u8, symbols: bool) -> u8 {
    let alternatives = lookalikes(letter, symbols);
    match random_index(3) {
        0 if !alternatives.is_empty() => pick(alternatives),
        1 => letter.to_ascii_uppercase(),
        _ => letter,
    }
}

pub fn generate(word: &str, len: usize, symbols: bool) -> Password {
    let len = len.clamp(MIN_LEN, MAX_LEN);
    let word = clean(word);
    let letters = &word[..word.len().min(word_room(len))];

    let mut classes = vec![LOWER, UPPER, DIGITS];
    if symbols {
        classes.push(SYMBOLS);
    }
    let pool = classes.concat();

    // Los caracteres al azar deben cubrir por sí solos todos los tipos.
    let random_count = len - letters.len();
    let random = loop {
        let random: Vec<u8> = (0..random_count).map(|_| pick(&pool)).collect();
        if classes.iter().all(|class| random.iter().any(|c| class.contains(c))) {
            break random;
        }
    };

    let mut from_word = vec![false; len];
    let mut placed = 0;
    while placed < letters.len() {
        let spot = random_index(len);
        if !from_word[spot] {
            from_word[spot] = true;
            placed += 1;
        }
    }

    let mut letters = letters.iter();
    let mut random = random.iter();
    let text = from_word
        .iter()
        .map(|&own| {
            char::from(if own {
                fuzz(*letters.next().unwrap(), symbols)
            } else {
                *random.next().unwrap()
            })
        })
        .collect();

    Password {
        text,
        from_word,
        word_len: word.len(),
        bits: (random_count as f64 * (pool.len() as f64).log2()) as u32,
    }
}

impl Password {
    /// JSON para la pantalla. Ningún carácter posible necesita escape.
    pub fn to_json(&self) -> String {
        let mask: String = self.from_word.iter().map(|&w| if w { '1' } else { '0' }).collect();
        format!(
            r#"{{"text":"{}","mask":"{}","wordLen":{},"bits":{}}}"#,
            self.text, mask, self.word_len, self.bits
        )
    }
}

/// Si `candidate` es una versión posterior a `installed`. Solo acepta números
/// separados por puntos; cualquier otra cosa no cuenta como versión nueva.
pub fn is_newer(candidate: &str, installed: &str) -> bool {
    fn parse(version: &str) -> Option<Vec<u32>> {
        let mut parts = version
            .split('.')
            .map(|part| {
                let digits = !part.is_empty() && part.bytes().all(|c| c.is_ascii_digit());
                digits.then(|| part.parse().ok()).flatten()
            })
            .collect::<Option<Vec<u32>>>()?;
        // 1.0 y 1.0.0 son la misma versión.
        while parts.last() == Some(&0) {
            parts.pop();
        }
        Some(parts)
    }
    matches!((parse(candidate), parse(installed)), (Some(c), Some(i)) if c > i)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashSet;

    #[test]
    fn respects_length_classes_and_word_share() {
        for word in ["", "guitarra", "Ñandú azul", "supercalifragilistico", "🎸"] {
            for len in [8, 9, 12, 20, 40] {
                for symbols in [true, false] {
                    for _ in 0..200 {
                        let p = generate(word, len, symbols);
                        let has = |set: &[u8]| p.text.bytes().any(|c| set.contains(&c));
                        assert_eq!(p.text.len(), len);
                        assert!(has(LOWER) && has(UPPER) && has(DIGITS));
                        assert_eq!(has(SYMBOLS), symbols);
                        let own = p.from_word.iter().filter(|w| **w).count();
                        assert_eq!(own, clean(word).len().min(word_room(len)));
                    }
                }
            }
        }
    }

    #[test]
    fn keeps_word_letters_in_order() {
        for _ in 0..500 {
            let p = generate("guitarra", 20, true);
            let own = p.text.bytes().zip(&p.from_word).filter(|(_, w)| **w).map(|(c, _)| c);
            for (c, letter) in own.zip(*b"guitarra") {
                assert!(
                    c.to_ascii_lowercase() == letter || lookalikes(letter, true).contains(&c),
                    "{} no viene de {}",
                    char::from(c),
                    char::from(letter)
                );
            }
        }
    }

    #[test]
    fn same_word_never_repeats() {
        let all: HashSet<_> = (0..5000).map(|_| generate("guitarra", 12, true).text).collect();
        assert_eq!(all.len(), 5000);
    }

    #[test]
    fn random_index_is_uniform() {
        let mut counts = [0u32; 72];
        for _ in 0..720_000 {
            counts[random_index(72)] += 1;
        }
        assert!(counts.iter().all(|c| (9_400..10_600).contains(c)), "{counts:?}");
    }

    #[test]
    fn clamps_length_and_cleans_word() {
        assert_eq!(generate("", 0, true).text.len(), MIN_LEN);
        assert_eq!(generate("", 999, true).text.len(), MAX_LEN);
        assert_eq!(clean("Ñandú Azul!"), b"nanduazul");
    }

    #[test]
    fn compares_versions_by_number() {
        assert!(is_newer("0.2.1", "0.2.0"));
        assert!(is_newer("0.10.0", "0.9.9"));
        assert!(is_newer("1.0", "0.9.9"));
        for not_newer in ["0.2.0", "0.1.9", "0.2", "", "0.3-beta", "+1.0", "1..0", "9');x('", "99999999999"] {
            assert!(!is_newer(not_newer, "0.2.0"), "{not_newer}");
        }
    }

    #[test]
    fn strength_ignores_the_word() {
        assert_eq!(generate("guitarra", 20, true).bits, 74);
        assert_eq!(generate("", 20, true).bits, 123);
    }
}
