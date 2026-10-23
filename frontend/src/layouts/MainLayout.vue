<template>
  <el-container class="app-layout">
    <el-header class="app-header">
      <strong>校园资源服务平台</strong>
      <nav class="app-nav">
        <router-link to="/student">学生端</router-link>
        <router-link to="/teacher">教师端</router-link>
        <router-link to="/admin">管理员端</router-link>
      </nav>
    </el-header>
    <el-main>
      <router-view />
    </el-main>
  </el-container>
</template>

<style scoped>
.app-layout {
  min-height: 100vh;
}

.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #ffffff;
  border-bottom: 1px solid #e5e7eb;
}

.app-nav {
  display: flex;
  gap: 20px;
}

.app-nav a {
  color: #4b5563;
  text-decoration: none;
}

.app-nav a.router-link-active {
  color: #2563eb;
  font-weight: 600;
}
</style>
