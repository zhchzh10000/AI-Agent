'use strict'
const path = require('path')

function resolve(dir) {
    return path.join(__dirname, dir)
}

const CompressionPlugin = require('compression-webpack-plugin')

const name = process.env.VUE_APP_TITLE || 'AI-Agent' // 网页标题

const port = process.env.port || process.env.npm_config_port || 8080 // 端口（80 在 Windows 上可能有权限或占用问题，改用 8080）

// vue.config.js 配置说明
//官方vue.config.js 参考文档 https://cli.vuejs.org/zh/config/#css-loaderoptions
// 这里只列一部分，具体配置参考文档
module.exports = {
    // 禁用并行编译，避免 Windows 上 jest-worker kill EPERM 错误（Node 21+）
    parallel: false,
    // 部署路径。生产环境可通过 .env.production 或 .env.production.local 设置 VUE_APP_PUBLIC_PATH（如子路径部署填 /ai-agent/）
    publicPath: process.env.NODE_ENV === "production"
        ? (process.env.VUE_APP_PUBLIC_PATH || "/")
        : "/",
    // 在npm run build 或 yarn build 时 ，生成文件的目录名称（要和baseUrl的生产环境路径一致）（默认dist）
    outputDir: 'dist',
    // 用于放置生成的静态资源 (js、css、img、fonts) 的；（项目打包之后，静态资源会放在这个文件夹下）
    assetsDir: 'static',
    // 如果你不需要生产环境的 source map，可以将其设置为 false 以加速生产环境构建。
    productionSourceMap: false,
    transpileDependencies: ['quill', 'pdfjs-dist', /@visactor/],
    // webpack-dev-server 相关配置
    devServer: {
        host: '0.0.0.0',
        port: port,
        open: true,
        // 关闭 dev server 默认的 gzip 压缩中间件(webpack-dev-server v3 默认 compress:true)。
        // 压缩会拦截 res.write 把 SSE 数据喂给 gzip stream，而 SSE 代理不会调 res.flush()，
        // 导致流式 think/chunk 小增量被攒在 gzip buffer 里、延迟数秒后批量到达浏览器
        // （表现为「思考内容同一毫秒几十条一起到、不流式」）。生产环境走 Nginx，另有 proxy_buffering 配置，不受影响。
        compress: false,
        proxy: {
            [process.env.VUE_APP_BASE_API]: {
                target: 'http://localhost:8001/',//本地开发环境
                changeOrigin: true,
                pathRewrite: {
                    ['^' + process.env.VUE_APP_BASE_API]: ''
                },
                /**
                 * 减轻开发代理对 SSE 的缓冲，避免技能/对话流式接口直到响应结束才一次性到达，
                 * 从而出现「不流式、停止钮要等很久才变回发送」等现象。生产环境若经 Nginx，需对应关闭 proxy_buffering。
                 */
                onProxyRes(proxyRes, req, res) {
                    const ct = proxyRes && proxyRes.headers && proxyRes.headers['content-type']
                    if (ct && String(ct).toLowerCase().includes('text/event-stream')) {
                        proxyRes.headers['cache-control'] = 'no-cache, no-transform'
                        proxyRes.headers['x-accel-buffering'] = 'no'
                        if (res && typeof res.setHeader === 'function') {
                            res.setHeader('X-Accel-Buffering', 'no')
                            res.setHeader('Cache-Control', 'no-cache, no-transform')
                        }
                    }
                }
            },
        },
        disableHostCheck: true
    },
    css: {
        loaderOptions: {
            sass: {
                sassOptions: { outputStyle: "expanded" }
            }
        }
    },
    configureWebpack: {
        name: name,
        resolve: {
            alias: {
                '@': resolve('src'),
                'docx': resolve('node_modules/docx/dist/index.umd.cjs')
            }
        },
        plugins: [
            // http://doc.ruoyi.vip/ruoyi-vue/other/faq.html#使用gzip解压缩静态文件
            new CompressionPlugin({
                cache: false,                                  // 不启用文件缓存
                test: /\.(js|css|html|jpe?g|png|gif|svg)?$/i,  // 压缩文件格式
                filename: '[path][base].gz[query]',            // 压缩后的文件名
                algorithm: 'gzip',                             // 使用gzip压缩
                minRatio: 0.8,                                 // 压缩比例，小于 80% 的文件不会被压缩
                deleteOriginalAssets: false                    // 压缩后删除原文件
            })
        ],
    },
    chainWebpack(config) {
        config.plugins.delete('preload') // TODO: need test
        config.plugins.delete('prefetch') // TODO: need test

        // set svg-sprite-loader
        config.module
            .rule('svg')
            .exclude.add(resolve('src/assets/icons'))
            .end()
        config.module
            .rule('icons')
            .test(/\.svg$/)
            .include.add(resolve('src/assets/icons'))
            .end()
            .use('svg-sprite-loader')
            .loader('svg-sprite-loader')
            .options({
                symbolId: 'icon-[name]'
            })
            .end()

        config.when(process.env.NODE_ENV !== 'development', config => {
            config
                .plugin('ScriptExtHtmlWebpackPlugin')
                .after('html')
                .use('script-ext-html-webpack-plugin', [{
                    // `runtime` must same as runtimeChunk name. default is `runtime`
                    inline: /runtime\..*\.js$/
                }])
                .end()

            config.optimization.splitChunks({
                chunks: 'all',
                cacheGroups: {
                    libs: {
                        name: 'chunk-libs',
                        test: /[\\/]node_modules[\\/]/,
                        priority: 10,
                        chunks: 'initial' // only package third parties that are initially dependent
                    },
                    elementUI: {
                        name: 'chunk-elementUI', // split elementUI into a single package
                        test: /[\\/]node_modules[\\/]_?element-ui(.*)/, // in order to adapt to cnpm
                        priority: 20 // the weight needs to be larger than libs and app or it will be packaged into libs or app
                    },
                    commons: {
                        name: 'chunk-commons',
                        test: resolve('src/components'), // can customize your rules
                        minChunks: 3, //  minimum common number
                        priority: 5,
                        reuseExistingChunk: true
                    }
                }
            })
            config.optimization.runtimeChunk('single')
        })
    }
}
