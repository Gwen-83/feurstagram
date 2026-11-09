const releaseUrl = "./version.json";

async function loadRelease() {
  try {
    const response = await fetch(releaseUrl, { cache: "no-store" });
    if (!response.ok) {
      throw new Error(`HTTP ${response.status}`);
    }

    const data = await response.json();
    const versionName = data.versionName || "Inconnue";
    const versionCode = data.versionCode
      ? `Build ${data.versionCode}`
      : "Build —";
    const apkUrl = data.apkUrl || "#";
    const notes = Array.isArray(data.releaseNotes)
      ? data.releaseNotes
      : [data.releaseNotes || "Aucune note de version disponible."];

    document.getElementById("versionName").textContent = versionName;
    document.getElementById("versionCode").textContent = versionCode;
    document.getElementById("downloadLink").href = apkUrl;

    const notesList = document.getElementById("releaseNotes");
    notesList.innerHTML = "";

    notes.forEach((note) => {
      const li = document.createElement("li");
      li.textContent = note;
      notesList.appendChild(li);
    });
  } catch (error) {
    document.getElementById("versionName").textContent = "Erreur de chargement";
    document.getElementById("versionCode").textContent = "—";
    document.getElementById("downloadLink").href = "#";
    document.getElementById("downloadLink").textContent =
      "Téléchargement indisponible";
    document.getElementById("releaseNotes").innerHTML =
      "<li>Impossible de charger la version. Vérifiez le fichier version.json.</li>";
    console.error("Version loading failed:", error);
  }
}

loadRelease();
