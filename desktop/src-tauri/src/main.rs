#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use reqwest::{Client, Method, Url};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::{sync::Mutex, time::Duration};
use tauri::State;

#[derive(Clone, Deserialize)]
struct ConnectionSettings {
    url: String,
    username: String,
    password: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
enum Request {
    Tasks,
    CellStock { address: String },
    Products,
    Cells,
    Stock,
    Journal,
    CreateTask { payload: Value },
    CancelTask { id: String },
}

#[derive(Debug, Serialize)]
struct ApiError {
    status: Option<u16>,
    code: Option<String>,
    message: String,
}

impl ApiError {
    fn new(message: &str) -> Self {
        Self {
            status: None,
            code: None,
            message: message.into(),
        }
    }
}

struct WarehouseApi {
    client: Client,
    connection: Mutex<Option<ConnectionSettings>>,
}

fn normalize_api_url(input: &str) -> Result<Url, ApiError> {
    let mut url = Url::parse(input.trim())
        .map_err(|_| ApiError::new("Введите полный адрес HTTP-сервиса 1С."))?;
    if !matches!(url.scheme(), "http" | "https")
        || !url.has_host()
        || !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
    {
        return Err(ApiError::new(
            "Укажите адрес HTTP-сервиса 1С без параметров и учётных данных.",
        ));
    }
    let path = url.path().trim_end_matches('/');
    let base_path = path.strip_suffix("/tasks").unwrap_or(path).to_owned();
    url.set_path(&base_path);
    Ok(url)
}

#[tauri::command]
fn configure_api(
    mut settings: Option<ConnectionSettings>,
    api: State<'_, WarehouseApi>,
) -> Result<Option<String>, ApiError> {
    let url = if let Some(settings) = &mut settings {
        settings.url = normalize_api_url(&settings.url)?.into();
        Some(settings.url.clone())
    } else {
        None
    };
    *api.connection
        .lock()
        .map_err(|_| ApiError::new("Настройки подключения недоступны."))? = settings;
    Ok(url)
}

#[tauri::command]
async fn request_api(request: Request, api: State<'_, WarehouseApi>) -> Result<Value, ApiError> {
    let settings = api
        .connection
        .lock()
        .map_err(|_| ApiError::new("Настройки подключения недоступны."))?
        .clone()
        .ok_or_else(|| ApiError::new("Укажите адрес HTTP-сервиса 1С в настройках подключения."))?;
    let mut url = Url::parse(&settings.url)
        .map_err(|_| ApiError::new("Некорректный адрес HTTP-сервиса 1С."))?;
    let (method, segments, payload) = match &request {
        Request::Tasks => (Method::GET, vec!["tasks"], None),
        Request::CellStock { address } => {
            (Method::GET, vec!["cells", address.as_str(), "stock"], None)
        }
        Request::Products => (Method::GET, vec!["products"], None),
        Request::Cells => (Method::GET, vec!["cells"], None),
        Request::Stock => (Method::GET, vec!["stock"], None),
        Request::Journal => (Method::GET, vec!["journal"], None),
        Request::CreateTask { payload } => (Method::POST, vec!["tasks"], Some(payload)),
        Request::CancelTask { id } => (Method::POST, vec!["tasks", id.as_str(), "cancel"], None),
    };
    url.path_segments_mut()
        .map_err(|_| ApiError::new("Некорректный адрес HTTP-сервиса 1С."))?
        .pop_if_empty()
        .extend(segments);

    let creating = matches!(&request, Request::CreateTask { .. });
    let mut request = api
        .client
        .request(method, url)
        .header("Accept", "application/json");
    if !settings.username.is_empty() {
        request = request.basic_auth(settings.username, Some(settings.password));
    }
    if let Some(payload) = payload {
        request = request.json(payload);
    }
    let response = request.send().await.map_err(|error| {
        if creating && !error.is_connect() {
            ApiError::new("1С не подтвердила создание. Проверьте список заданий перед повтором.")
        } else if error.is_timeout() {
            ApiError::new("1С не ответила вовремя. Повторите запрос.")
        } else {
            ApiError::new("Нет связи с 1С. Проверьте адрес сервиса и подключение к сети.")
        }
    })?;
    let status = response.status();
    let bytes = response.bytes().await.map_err(|_| {
        ApiError::new(if creating {
            "Ответ 1С прерван. Проверьте список заданий перед повтором."
        } else {
            "Не удалось прочитать ответ 1С."
        })
    })?;
    let json =
        serde_json::from_slice::<Value>(bytes.strip_prefix(&[0xEF, 0xBB, 0xBF]).unwrap_or(&bytes));
    if status.is_success() {
        return json.map_err(|_| {
            ApiError::new(if creating {
                "1С вернула неожиданный ответ. Проверьте список заданий перед повтором."
            } else {
                "1С вернула ответ в неожиданном формате. Проверьте адрес публикации."
            })
        });
    }
    let data = json.ok();
    let code = data
        .as_ref()
        .and_then(|value| value["code"].as_str())
        .map(str::to_owned);
    let message = data
        .as_ref()
        .and_then(|value| value["message"].as_str())
        .filter(|value| !value.is_empty())
        .map(str::to_owned)
        .unwrap_or_else(|| match status.as_u16() {
            401 => "1С требует входа. Проверьте логин и пароль в настройках.".into(),
            403 => "У пользователя 1С нет доступа к этой операции.".into(),
            _ => format!("Сервис 1С вернул HTTP {}.", status.as_u16()),
        });
    Err(ApiError {
        status: Some(status.as_u16()),
        code,
        message,
    })
}

fn main() {
    let client = Client::builder()
        .connect_timeout(Duration::from_secs(5))
        .timeout(Duration::from_secs(12))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .expect("HTTP client initialization failed");
    tauri::Builder::default()
        .manage(WarehouseApi {
            client,
            connection: Mutex::new(None),
        })
        .invoke_handler(tauri::generate_handler![configure_api, request_api])
        .run(tauri::generate_context!())
        .expect("Smart Warehouse Desktop startup failed");
}

#[cfg(test)]
mod tests {
    use super::normalize_api_url;

    #[test]
    fn normalizes_list_link_and_base_to_the_same_address() {
        for path in ["/wms/hs/api/tasks", "/wms/hs/api/tasks/", "/wms/hs/api/"] {
            let mut url = normalize_api_url(&format!("http://server:8080{path}")).unwrap();
            assert_eq!(url.as_str(), "http://server:8080/wms/hs/api");
            url.path_segments_mut().unwrap().extend(["tasks"]);
            assert_eq!(url.as_str(), "http://server:8080/wms/hs/api/tasks");
        }
    }

    #[test]
    fn preserves_escaped_publication_and_rejects_embedded_credentials() {
        let url = normalize_api_url("https://server/my%20warehouse/hs/api/tasks").unwrap();
        assert_eq!(url.as_str(), "https://server/my%20warehouse/hs/api");
        assert!(normalize_api_url("http://user:pass@server/wms/hs/api/tasks").is_err());
    }
}
