import Vue from 'vue'
import Router from 'vue-router'

Vue.use(Router)

/* Layout */
import Layout from '@/layout'

/**
 * Note: 路由配置项
 *
 * hidden: true                     // 当设置 true 的时候该路由不会再侧边栏出现 如401，login等页面，或者如一些编辑页面/edit/1
 * alwaysShow: true                 // 当你一个路由下面的 children 声明的路由大于1个时，自动会变成嵌套的模式--如组件页面
 *                                  // 只有一个时，会将那个子路由当做根路由显示在侧边栏--如引导页面
 *                                  // 若你想不管路由下面的 children 声明的个数都显示你的根路由
 *                                  // 你可以设置 alwaysShow: true，这样它就会忽略之前定义的规则，一直显示根路由
 * redirect: noRedirect             // 当设置 noRedirect 的时候该路由在面包屑导航中不可被点击
 * name:'router-name'               // 设定路由的名字，一定要填写不然使用<keep-alive>时会出现各种问题
 * query: '{"id": 1, "name": "ry"}' // 访问路由的默认传递参数
 * roles: ['admin', 'common']       // 访问路由的角色权限
 * permissions: ['a:a:a', 'b:b:b']  // 访问路由的菜单权限
 * meta : {
    noCache: true                   // 如果设置为true，则不会被 <keep-alive> 缓存(默认 false)
    title: 'title'                  // 设置该路由在侧边栏和面包屑中展示的名字
    icon: 'svg-name'                // 设置该路由的图标，对应路径src/assets/icons/svg
    breadcrumb: false               // 如果设置为false，则不会在breadcrumb面包屑中显示
    activeMenu: '/system/user'      // 当路由设置了该属性，则会高亮相对应的侧边栏。
  }
 */

// 公共路由
export const constantRoutes = [
    {
        path: '/redirect',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '/redirect/:path(.*)',
                component: () => import('@/views/redirect')
            }
        ]
    },
    {
        path: '/login',
        component: () => import('@/views/login'),
        hidden: true
    },
    {
        path: '/register',
        component: () => import('@/views/register'),
        hidden: true
    },
    {
        path: '/404',
        component: () => import('@/views/error/404'),
        hidden: true
    },
    {
        path: '/401',
        component: () => import('@/views/error/401'),
        hidden: true
    },
    {
        path: '/',
        redirect: '/statistics',
    },
    {
        path: '/agentManagement',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/agentManagement/index'),
                name: 'agentManagement',
                meta: { title: '智能体管理', icon: 'guide', activeMenu: '/agentManagement' }
            },
            {
                path: 'score/:agentId(\\d+)',
                component: () => import('@/views/agentManagement/agentScoreStats'),
                name: 'agentScoreStats',
                meta: { title: '数据统计', activeMenu: '/agentManagement' }
            }
        ]
    },
    {
        path: '/agentChat',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/agentChat/index'),
                name: 'agentChat',
                meta: { title: '智能体聊天', icon: 'message', activeMenu: '/agentManagement' }
            }
        ]
    },
    {
        path: '/agentChat/skills',
        redirect: (to) => ({
            path: '/agentChat',
            query: { ...to.query, panel: 'skills', section: to.query.section || 'skills' }
        })
    },
    {
        path: '/agentChat/skills/create',
        redirect: (to) => ({
            path: '/agentChat',
            query: { ...to.query, panel: 'skills-create' }
        })
    },
    {
        path: '/agentChat/skills/detail/:id',
        redirect: (to) => ({
            path: '/agentChat',
            query: { ...to.query, panel: 'skills-detail', skillId: to.params.id }
        })
    },
    {
        path: '/knowledgeBaseManagement',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/knowledgeBaseManagement/index'),
                name: 'knowledgeBaseManagement',
                meta: { title: '知识库管理', icon: 'documentation', activeMenu: '/knowledgeBaseManagement' }
            }
        ]
    },
    {
        path: '/statistics',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/statistics/index'),
                name: 'statistics',
                meta: { title: '统计首页', icon: 'chart', activeMenu: '/statistics' }
            }
        ]
    },
    {
        path: '/batchQa',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/batchQa/index'),
                name: 'BatchQa',
                meta: { title: '批量评测', icon: 'chart', activeMenu: '/batchQa' }
            }
        ]
    },
    {
        path: '/partner',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/partner/index'),
                name: 'Partner',
                meta: { title: '智能伙伴', icon: 'skill', activeMenu: '/partner' }
            },
            {
                path: 'use/:id',
                component: () => import('@/views/skillCenter/use'),
                name: 'PartnerUse',
                meta: { title: '使用技能', partnerPage: true, activeMenu: '/partner' }
            },
            {
                path: 'settings',
                component: () => import('@/views/partner/settings/index'),
                name: 'PartnerSettings',
                meta: { title: '智能伙伴设置', activeMenu: '/partner' },
                children: [
                    {
                        path: '',
                        component: () => import('@/views/partner/settings/SkillsPage'),
                        name: 'PartnerSettingsSkills',
                        meta: { title: '智能伙伴设置', activeMenu: '/partner' }
                    },
                    {
                        path: 'create',
                        component: () => import('@/views/skillCenter/create'),
                        name: 'PartnerSkillCreate',
                        meta: { title: '新建技能', activeMenu: '/partner', partnerCreate: true }
                    },
                    {
                        path: 'detail/:id',
                        component: () => import('@/views/skillCenter/detail'),
                        name: 'PartnerSkillDetail',
                        meta: { title: '技能详情', activeMenu: '/partner', partnerDetail: true }
                    }
                ]
            },
            {
                path: 'settings/workspace',
                redirect: { path: '/partner/settings', query: { section: 'workspace' } }
            },
            {
                path: 'settings/manage',
                redirect: { path: '/partner/settings', query: { section: 'skills' } }
            }
        ]
    },
    {
        path: '/skillCenter',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/skillCenter/index'),
                name: 'SkillCenter',
                meta: { title: '技能中心', icon: 'skill', activeMenu: '/skillCenter' }
            },
            {
                path: 'create',
                component: () => import('@/views/skillCenter/create'),
                name: 'SkillCreate',
                meta: { title: '创建技能', activeMenu: '/skillCenter' }
            },
            {
                path: 'detail/:id',
                component: () => import('@/views/skillCenter/detail'),
                name: 'SkillDetail',
                meta: { title: '技能详情', activeMenu: '/skillCenter' }
            },
            {
                path: 'use/:id',
                component: () => import('@/views/skillCenter/use'),
                name: 'SkillUse',
                meta: { title: '使用技能', activeMenu: '/skillCenter' }
            }
        ]
    },
    {
        path: '/user',
        component: Layout,
        hidden: true,
        redirect: 'noredirect',
        children: [
            {
                path: 'profile',
                component: () => import('@/views/system/user/profile/index'),
                name: 'Profile',
                meta: { title: '个人中心', icon: 'user' }
            }
        ]
    },

    {
        path: '/editor',
        component: () => import('@/views/editor'),
    },
    {
        path: '/workArtifactPreview',
        component: () => import('@/views/workArtifactPreview/index'),
        hidden: true,
        meta: { title: '产物预览' }
    },
    {
        path: '/workbenchSkills',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/workbenchSkills/index'),
                name: 'workbenchSkills',
                meta: { title: '工作台技能', activeMenu: '/agentManagement' }
            }
        ]
    },
    {
        path: '/workbenchAudit',
        component: Layout,
        hidden: true,
        children: [
            {
                path: '',
                component: () => import('@/views/agentManagement/workbenchAudit/index'),
                name: 'workbenchAudit',
                meta: { title: '运行审计', activeMenu: '/agentManagement' }
            }
        ]
    },
    {
        path: '/public/chat',
        component: () => import('@/views/agentChat/index'),
        hidden: true,
        meta: { title: '智能体聊天', noAuth: true }
    },
    {
        path: '/skill-market',
        component: () => import('@/views/partner/settings/index'),
        hidden: true,
        meta: { title: '技能市场' },
        children: [
            {
                path: '',
                component: () => import('@/views/partner/settings/SkillsPage'),
                name: 'SkillMarket',
                meta: { title: '技能市场' }
            },
            {
                path: 'create',
                component: () => import('@/views/skillCenter/create'),
                name: 'SkillMarketCreate',
                meta: { title: '新建技能', partnerCreate: true }
            },
            {
                path: 'detail/:id',
                component: () => import('@/views/skillCenter/detail'),
                name: 'SkillMarketDetail',
                meta: { title: '技能详情', partnerDetail: true }
            }
        ]
    },
    {
        path: '/publish/skill/:publishKey/detail',
        component: () => import('@/views/skillCenter/publishDetail'),
        hidden: true,
        meta: { title: '技能发布说明', noAuth: true }
    },
    {
        path: '/publish/skill/:publishKey',
        component: () => import('@/views/skillCenter/use'),
        hidden: true,
        meta: { title: '使用技能', publishPage: true }
    },
    {
        path: '/publish/agent/:uniqueKey/detail',
        component: () => import('@/views/agentManagement/publishDetail'),
        hidden: true,
        meta: { title: '智能体发布说明', noAuth: true }
    },
    {
        path: '/knowledgeBaseManagement/detailPage',
        component: Layout,
        children: [
            {
                path: '/knowledgeBaseManagement/detailPage',
                component: (resolve) => require(['@/views/knowledgeBaseManagement/detailPage.vue'], resolve),
                hidden: true,
                name: 'detailPage',
                meta: {
                    title: '知识库查看',
                    activeMenu: '/knowledgeBaseManagement'
                }
            },
        ]
    },
    {
        path: '/knowledgeBaseManagement/allKnowledgePage',
        component: Layout,
        children: [
            {
                path: '/knowledgeBaseManagement/allKnowledgePage',
                component: (resolve) => require(['@/views/knowledgeBaseManagement/allKnowledgePage.vue'], resolve),
                hidden: true,
                name: 'allKnowledgePage',
                meta: {
                    title: '全部知识库',
                    activeMenu: '/knowledgeBaseManagement'
                }
            },
        ]
    },
    {
        path: '/knowledgeBaseManagement/addFilePage',
        component: Layout,
        children: [
            {
                path: '/knowledgeBaseManagement/addFilePage',
                component: (resolve) => require(['@/views/knowledgeBaseManagement/addFilePage.vue'], resolve),
                hidden: true,
                name: 'addFilePage',
                meta: {
                    title: '添加文件',
                    activeMenu: '/knowledgeBaseManagement',
                    noCache: true
                }
            },
        ]
    },

    {
        path: '/knowledgeBaseManagement/addEditPage',
        component: Layout,
        children: [
            {
                path: '/knowledgeBaseManagement/addEditPage',
                component: (resolve) => require(['@/views/knowledgeBaseManagement/addEditPage.vue'], resolve),
                hidden: true,
                name: 'addEditPage',
                meta: {
                    title: '文章',
                    activeMenu: '/knowledgeBaseManagement'
                }
            },
        ]
    },
    {
        path: '/knowledgeBaseManagement/auditRecord',
        component: Layout,
        children: [
            {
                path: '/knowledgeBaseManagement/auditRecord',
                component: (resolve) => require(['@/views/knowledgeBaseManagement/auditRecord.vue'], resolve),
                hidden: true,
                name: 'auditRecord',
                meta: {
                    title: '审核记录',
                    activeMenu: '/knowledgeBaseManagement'
                }
            },
        ]
    },
    {
        path: '/knowledgeBaseManagement/failedDocuments',
        component: Layout,
        children: [
            {
                path: '/knowledgeBaseManagement/failedDocuments',
                component: (resolve) => require(['@/views/knowledgeBaseManagement/failedDocuments.vue'], resolve),
                hidden: true,
                name: 'failedDocuments',
                meta: {
                    title: '处理失败文档',
                    activeMenu: '/knowledgeBaseManagement'
                }
            },
        ]
    },
]

// 动态路由，基于用户权限动态去加载
export const dynamicRoutes = [
    {
        path: '/system/user-auth',
        component: Layout,
        hidden: true,
        permissions: ['system:user:edit'],
        children: [
            {
                path: 'role/:userId(\\d+)',
                component: () => import('@/views/system/user/authRole'),
                name: 'AuthRole',
                meta: { title: '分配角色', activeMenu: '/system/user' }
            }
        ]
    },
    {
        path: '/system/role-auth',
        component: Layout,
        hidden: true,
        permissions: ['system:role:edit'],
        children: [
            {
                path: 'user/:roleId(\\d+)',
                component: () => import('@/views/system/role/authUser'),
                name: 'AuthUser',
                meta: { title: '分配用户', activeMenu: '/system/role' }
            }
        ]
    },
    {
        path: '/system/dict-data',
        component: Layout,
        hidden: true,
        permissions: ['system:dict:list'],
        children: [
            {
                path: 'index/:dictId(\\d+)',
                component: () => import('@/views/system/dict/data'),
                name: 'Data',
                meta: { title: '字典数据', activeMenu: '/system/dict' }
            }
        ]
    },
    {
        path: '/monitor/job-log',
        component: Layout,
        hidden: true,
        permissions: ['monitor:job:list'],
        children: [
            {
                path: 'index/:jobId(\\d+)',
                component: () => import('@/views/monitor/job/log'),
                name: 'JobLog',
                meta: { title: '调度日志', activeMenu: '/monitor/job' }
            }
        ]
    },
    {
        path: '/tool/gen-edit',
        component: Layout,
        hidden: true,
        permissions: ['tool:gen:edit'],
        children: [
            {
                path: 'index/:tableId(\\d+)',
                component: () => import('@/views/tool/gen/editTable'),
                name: 'GenEdit',
                meta: { title: '修改生成配置', activeMenu: '/tool/gen' }
            }
        ]
    }
]

// 防止连续点击多次路由报错
let routerPush = Router.prototype.push
let routerReplace = Router.prototype.replace
// push
Router.prototype.push = function push(location) {
    return routerPush.call(this, location).catch(err => err)
}
// replace
Router.prototype.replace = function push(location) {
    return routerReplace.call(this, location).catch(err => err)
}

export default new Router({
    mode: 'history', // 去掉url中的#
    base: process.env.BASE_URL || '/', // 子路径部署时与 publicPath 一致
    scrollBehavior: () => ({ y: 0 }),
    routes: constantRoutes
})
