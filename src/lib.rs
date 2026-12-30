//! MEGA OPTIMIZER: instalador de modpacks .mrpack (Modrinth).
use jni::objects::{JObject, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use serde::Deserialize;
use sha2::{Digest, Sha512};
use std::collections::HashMap;
use std::error::Error;
use std::fs::{self, File};
use std::io::{self, Read};
use std::path::{Component, Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::Mutex;

type Res<T> = Result<T, Box<dyn Error>>;

// Sitios de descarga que permite el formato .mrpack
const SITIOS: [&str; 4] = [
    "https://cdn.modrinth.com/",
    "https://github.com/",
    "https://raw.githubusercontent.com/",
    "https://gitlab.com/",
];

#[derive(Deserialize)]
pub struct Indice {
    pub name: String,
    pub files: Vec<Archivo>,
    pub dependencies: HashMap<String, String>,
}

#[derive(Deserialize)]
pub struct Archivo {
    pub path: String,
    pub hashes: HashMap<String, String>,
    pub downloads: Vec<String>,
    pub env: Option<HashMap<String, String>>,
}

/// Rechaza rutas que intenten salirse de la carpeta del juego.
pub fn ruta_segura(base: &Path, ruta: &str) -> Res<PathBuf> {
    let p = Path::new(ruta);
    let valida = !ruta.is_empty()
        && !ruta.contains('\\')
        && p.components().all(|c| matches!(c, Component::Normal(_)));
    if !valida {
        return Err(format!("Ruta peligrosa en el modpack: {ruta}").into());
    }
    Ok(base.join(p))
}

fn sha512(datos: &[u8]) -> String {
    Sha512::digest(datos).iter().map(|b| format!("{b:02x}")).collect()
}

fn descargar(a: &Archivo, destino: &Path) -> Res<()> {
    let esperado = a.hashes.get("sha512").ok_or("Falta el sha512")?;
    if fs::read(destino).map(|d| &sha512(&d) == esperado).unwrap_or(false) {
        return Ok(()); // ya estaba descargado
    }
    for url in a.downloads.iter().filter(|u| SITIOS.iter().any(|s| u.starts_with(s))) {
        let Ok(resp) = ureq::get(url).call() else { continue };
        let mut datos = Vec::new();
        if resp.into_reader().read_to_end(&mut datos).is_ok() && &sha512(&datos) == esperado {
            if let Some(dir) = destino.parent() {
                fs::create_dir_all(dir)?;
            }
            fs::write(destino, datos)?;
            return Ok(());
        }
    }
    Err(format!("No se pudo descargar {}", a.path).into())
}

/// Descarga 4 archivos a la vez.
fn descargar_todo(pendientes: &[&Archivo], juego: &Path) -> Res<()> {
    let siguiente = AtomicUsize::new(0);
    let errores = Mutex::new(Vec::new());
    std::thread::scope(|hilos| {
        for _ in 0..4 {
            hilos.spawn(|| {
                while let Some(a) = pendientes.get(siguiente.fetch_add(1, Ordering::Relaxed)) {
                    let hecho = ruta_segura(juego, &a.path).and_then(|d| descargar(a, &d));
                    if let Err(e) = hecho {
                        errores.lock().unwrap().push(e.to_string());
                    }
                }
            });
        }
    });
    match errores.into_inner()?.first() {
        Some(e) => Err(e.clone().into()),
        None => Ok(()),
    }
}

/// Puente con Android: devuelve "" si todo salió bien, o el error.
#[no_mangle]
pub extern "system" fn Java_com_megaoptimizer_app_MainActivity_instalarRust<'l>(
    mut env: JNIEnv<'l>,
    _app: JObject<'l>,
    mrpack: JString<'l>,
    juego: JString<'l>,
) -> jstring {
    let mrpack: String = env.get_string(&mrpack).map(Into::into).unwrap_or_default();
    let juego: String = env.get_string(&juego).map(Into::into).unwrap_or_default();
    let mensaje = match instalar(Path::new(&mrpack), Path::new(&juego)) {
        Ok(_) => String::new(),
        Err(e) => e.to_string(),
    };
    env.new_string(mensaje).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

/// Instala el modpack en la carpeta `juego`.
pub fn instalar(mrpack: &Path, juego: &Path) -> Res<Indice> {
    let mut zip = zip::ZipArchive::new(File::open(mrpack)?)?;
    let indice: Indice = serde_json::from_reader(zip.by_name("modrinth.index.json")?)?;

    // Se saltan los archivos que solo sirven en servidores
    let pendientes: Vec<&Archivo> = indice.files.iter()
        .filter(|a| {
            a.env.as_ref().and_then(|e| e.get("client")).map_or(true, |c| c != "unsupported")
        })
        .collect();
    descargar_todo(&pendientes, juego)?;

    // Configuraciones incluidas; las de cliente se copian al final y ganan
    for prefijo in ["overrides/", "client-overrides/"] {
        for i in 0..zip.len() {
            let mut entrada = zip.by_index(i)?;
            let nombre = entrada.name().to_string();
            let Some(resto) = nombre.strip_prefix(prefijo) else { continue };
            if resto.is_empty() || entrada.is_dir() {
                continue;
            }
            let destino = ruta_segura(juego, resto)?;
            if let Some(dir) = destino.parent() {
                fs::create_dir_all(dir)?;
            }
            io::copy(&mut entrada, &mut File::create(destino)?)?;
        }
    }
    Ok(indice)
}

#[cfg(test)]
mod pruebas {
    use super::*;
    use std::io::Write;

    #[test]
    fn bloquea_rutas_peligrosas() {
        let base = Path::new("juego");
        assert!(ruta_segura(base, "mods/a.jar").is_ok());
        for mala in ["../a", "/etc/a", "mods/../../a", "..\\a", ""] {
            assert!(ruta_segura(base, mala).is_err(), "{mala}");
        }
    }

    #[test]
    fn instala_configuraciones() {
        let dir = std::env::temp_dir().join("mega_optimizer_prueba");
        fs::create_dir_all(&dir).unwrap();
        let pack = dir.join("p.mrpack");
        let mut z = zip::ZipWriter::new(File::create(&pack).unwrap());
        let op = zip::write::SimpleFileOptions::default();
        z.start_file("modrinth.index.json", op).unwrap();
        z.write_all(br#"{"name":"Prueba","files":[],"dependencies":{"minecraft":"1.21.11"}}"#).unwrap();
        z.start_file("overrides/config/a.txt", op).unwrap();
        z.write_all(b"hola").unwrap();
        z.finish().unwrap();

        let indice = instalar(&pack, &dir.join("juego")).unwrap();
        assert_eq!(indice.name, "Prueba");
        assert_eq!(fs::read(dir.join("juego/config/a.txt")).unwrap(), b"hola");
    }
}
