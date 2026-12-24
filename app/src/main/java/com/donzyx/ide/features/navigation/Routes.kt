package com.donzyx.ide.features.navigation

object Routes {
    // Group A — Onboarding, Auth, Diagnostics & Bootstrap
    const val SPLASH = "splash"
    const val AUTH = "auth/{mode}"
    fun auth(mode: String = "register") = "auth/$mode"
    const val DIAGNOSTICS = "diagnostics"
    const val DISTRO = "distro"
    const val INSTALL = "install"
    const val INSTALL_LOGS = "install_logs"
    const val PERMISSIONS = "permissions"
    const val AI_SETUP = "ai_setup"

    // Group B — Dashboard, Wizards & Explorer
    const val HOME = "home"
    const val PROJECT_TYPE = "project_type"
    const val CONFIG_WEB = "config_web"
    const val CONFIG_APK = "config_apk"
    const val CONFIG_PYTHON = "config_python"
    const val CONFIG_CPP = "config_cpp"
    const val PROJECTS = "projects"
    const val EXPLORER = "explorer/{projectId}"
    fun explorer(projectId: String = "active") = "explorer/$projectId"

    // Group C — Editor, Server & Builders
    const val EDITOR = "editor/{projectId}?file={file}"
    fun editor(projectId: String = "active", file: String = "") =
        "editor/$projectId?file=${java.net.URLEncoder.encode(file, "UTF-8")}"
    const val APK_BUILDER = "apk_builder/{projectId}"
    fun apkBuilder(projectId: String = "active") = "apk_builder/$projectId"
    const val WEB_SERVER = "web_server/{projectId}"
    fun webServer(projectId: String = "active") = "web_server/$projectId"
    const val PYTHON_CONSOLE = "python_console/{projectId}?file={file}"
    fun pythonConsole(projectId: String = "active", file: String = "") =
        "python_console/$projectId?file=${java.net.URLEncoder.encode(file, "UTF-8")}"
    const val CPP_CONSOLE = "cpp_console/{projectId}?file={file}"
    fun cppConsole(projectId: String = "active", file: String = "") =
        "cpp_console/$projectId?file=${java.net.URLEncoder.encode(file, "UTF-8")}"

    // Group D — Terminal, AI Chat, Agent, Diff, Voice & Models
    const val TERMINAL = "terminal"
    const val AI_CHAT = "ai_chat"
    const val SUBSCRIPTION = "subscription"
    const val AI_AGENT = "ai_agent"
    const val DIFF_VIEWER = "diff_viewer/{snapshotId}"
    fun diffViewer(snapshotId: String = "latest") = "diff_viewer/$snapshotId"
    const val VOICE_MODE = "voice_mode"
    const val API_KEYS = "api_keys"

    // Group E — MCP, Skills, Appearance, DB/Git, About
    const val MCP_SERVERS = "mcp_servers"
    const val SKILLS_PLUGINS = "skills_plugins"
    const val APPEARANCE = "appearance"
    const val DB_GIT = "db_git"
    const val PROFILE = "profile"
    const val ABOUT = "about"
    const val SETTINGS_HUB = "settings_hub"
}
