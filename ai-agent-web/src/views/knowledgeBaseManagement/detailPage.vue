<template>
  <div class="container">
    <div class="header-bar">
        <div class="left-section">
            <el-checkbox v-model="selectAll" @change="handleSelectAll">{{ total }} 分段</el-checkbox>
        </div>
        <div class="btn">
            <img src="../../assets/images/添加.png" alt="" @click="handleEditor('add')">
            <img src="../../assets/images/删除.png" alt="" @click="handleBatchDelete">
            <el-input placeholder="搜索" prefix-icon="el-icon-search" v-model="form.context" clearable @change="getList"></el-input>
        </div>
    </div>
    <div class="cont">
      <!-- 列表项 -->
      <div  class="list-item"  v-for="(item, index) in listData"  :key="item.id">
        <!-- 左侧复选框 -->
        <div class="checkbox-area">
          <el-checkbox v-model="item.checked"></el-checkbox>
        </div>
        <!-- 内容区域 -->
        <div class="content-area">
          <!-- 头部信息 -->
          <div class="header-info">
            <span class="segment-id"><i class="el-icon-s-grid"></i>{{ item.title }}</span>
            <!-- 操作按钮 -->
            <div class="action-area">
              <i class="el-icon-edit" @click="handleEditor('edit',item)"></i>
              <i class="el-icon-delete" @click="handleDelete(item.id)"></i>
            </div>
          </div>
          <!-- 主要内容 -->
          <div class="main-content">
            <span class="content-text" >{{ item.content }}</span>
          </div>
          <!-- 标签区域 -->
          <div class="tags-area">
            <span class="tag" v-for="(tag, tagIndex) in parseTags(item.tags)" :key="tagIndex">
              #{{ tag }}
            </span>
          </div>
        </div>
      </div>
    </div>
    <!--  -->
    <div class="pagination">
      <el-pagination background layout="prev, pager, next" :total="total" :current-page="this.form.pageNum" @size-change="handleSizes" @current-change="handleCurrent"></el-pagination>
    </div>
  </div>
</template>

<script>

import { data_list,del_data } from '@/api/knowledgeBaseManagement'

export default {
  name: 'detailPage',
  data() {
    return {
      form:{
        knowId:this.$route.query.knowId,//父id
        context: '',
        pageNum: 1,
        pageSize: 10,
      },
      listData: [],
      total:0,
      selectAll: false
    }
  },
  computed: {
    // 获取选中的项
    selectedItems() {
      return this.listData.filter(item => item.checked)
    }
  },
  watch: {
    // 监听列表选中状态，更新全选按钮
    listData: {
      handler(list) {
        if (list.length === 0) {
          this.selectAll = false
        } else {
          this.selectAll = list.every(item => item.checked)
        }
      },
      deep: true
    }
  },

  mounted() {
    this.form.knowId = this.$route.query.knowId?this.$route.query.knowId:null
    this.getList()
  },
  methods: {
    getList(){
      data_list(this.form).then(res => { 
        if(res&&res.code==200){
          this.listData = res.rows
          this.total = Number(res.total)
        }else{
          this.$message.error(res.msg)
        }
      })
    },
    handleCurrent(val) {
      this.form.pageNum = val;
      this.getList()
    },
    handleSizes(val) {
      this.form.pageSize = val;
      this.getList()
    },
    // 全选/取消全选
    handleSelectAll(val) {
      this.listData.forEach(item => {
        this.$set(item, 'checked', val)
      })
    },
    // 添加,编辑
    handleEditor(type,item) {
      this.dialogType = 'add'
      this.dialogVisible = true
      this.$router.push({
        path:'/knowledgeBaseManagement/addEditPage',
        query:{
          formData:JSON.stringify(item),
          type:type,
          knowId:this.$route.query.knowId
        }
      })
    },
    // 批量删除
    handleBatchDelete() {
      if (this.selectedItems.length === 0) {
        this.$message.warning('请先选择要删除的项')
        return
      }
      this.$confirm(`确认删除选中的 ${this.selectedItems.length} 项?`, '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        const selectedIds = this.selectedItems.map(item => item.id)
        // 批量删除，传递ID数组
        this.performDelete(selectedIds.join(','))
      })
    },

    // 删除单项
    handleDelete(id) {
      this.$confirm('确认删除该项?', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        this.performDelete(id)
      })
    },

    // 统一的删除执行方法
    performDelete(ids) {
      del_data(ids).then(res => {
        if (res && res.code === 200) {
          this.$message.success(res.msg)
          this.getList()
        } else {
          this.$message.error(res.msg)
        }
      })
    },
    //处理标签
    parseTags(tagsStr) {
      if (!tagsStr) return []
      try {
        // 如果是字符串格式的数组，尝试解析JSON
        if (typeof tagsStr === 'string' && tagsStr.startsWith('[') && tagsStr.endsWith(']')) {
          return JSON.parse(tagsStr)
        }
        // 如果已经是数组，直接返回
        if (Array.isArray(tagsStr)) {
          return tagsStr
        }
        // 普通字符串按中英文逗号分隔
        if (typeof tagsStr === 'string') {
          return tagsStr.split(/[,，]/).map(s => s.trim()).filter(Boolean)
        }
        return []
      } catch (error) {
        console.error('解析标签失败:', error)
        return []
      }
    },
  }
}
</script>

<style lang="scss" scoped>
.container {
  height: calc(100vh - 90px);
  padding: 20px;
  background: #fff;
  margin: 20px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  position: relative;

  .header-bar {
    display: flex;
    justify-content: space-between;
    align-items: center;
    flex-wrap: wrap;
    gap: 12px;
    min-height: 40px;
    height: auto;

    .left-section {
      display: flex;
      align-items: center;
      
      ::v-deep .el-checkbox__label {
        font-size: 14px;
        color: #333;
        font-weight: 500;
      }
    }
  }

  .btn {
    width: auto;
    max-width: 100%;
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    justify-content: flex-end;
    img {
        width: 30px;
        height: 30px;
        margin-right: 10px;
        cursor: pointer;
      transition: transform 0.2s;
      &:hover {
        transform: scale(1.1);
      }
    }
  }

  .cont {
    overflow-y: auto;
    margin-top: 10px;
    height: calc(100vh - 200px);
    .list-item {
      display: flex;
      align-items: flex-start;
      padding: 16px 12px;
      position: relative;
      background-color: #f3f5f8;
      border-radius: 8px;
      margin-bottom: 10px;
      // 复选框区域
      .checkbox-area {
        flex-shrink: 0;
        padding-right: 12px;
        padding-top: 2px;
      }

      // 内容区域
      .content-area {
        flex: 1;
        min-width: 0;

        // 头部信息
        .header-info {
          display: flex;
          align-items: center;
          justify-content: space-between;
          margin-bottom: 8px;
          font-size: 13px;
          color: #666;

          .segment-id {
            color: #333;
            font-weight: 500;
          }

          .divider {
            margin: 0 8px;
            color: #999;
          }

          .char-count,
          .recall-count {
            color: #888;
          }

          // 操作按钮
          .action-area {
            display: flex;
            gap: 12px;
            
            i {
              font-size: 16px;
              color: #999;
              cursor: pointer;
              transition: color 0.2s;

              &:hover {
                color: #1890ff;
              }

              &.el-icon-delete:hover {
                color: #f5222d;
              }
            }
          }
        }

        // 主要内容
        .main-content {
          margin-bottom: 15px;
          line-height: 1.6;
          font-size: 14px;
          color: #333;
          max-height: 65px;
          overflow: auto;
          .content-text {
            color: #555;
            word-break: break-all;
          }
        }

        // 标签区域
        .tags-area {
          display: flex;
          flex-wrap: wrap;
          align-items: center;
          gap: 6px 12px;
          line-height: 22px;
          min-height: 22px;
          height: auto;
          overflow: visible;
          .tag {
            font-size: 12px;
            color: #666;
            cursor: pointer;
            transition: color 0.2s;
            white-space: nowrap;
            line-height: 22px;
            height: 22px;
            display: inline-flex;
            align-items: center;

            &:hover {
              color: #1890ff;
            }
          }
        }
      }

      // 字符统计
      .char-stat {
        position: absolute;
        left: 50%;
        top: 50%;
        transform: translate(-50%, -50%);
        
        .stat-number {
          font-size: 16px;
          color: #f5222d;
          font-weight: 500;
        }
      }

    }
  }
    .pagination{
        position: absolute;
        bottom: 20px;
        text-align: center;
        width: 100%;
    }
}

// 自定义复选框样式
::v-deep .el-checkbox__inner {
    width: 18px;
    height: 18px;
  border-radius: 4px;
  
  &::after {
    left: 6px;
    top: 2px;
  }
}

::v-deep .el-checkbox__input.is-checked .el-checkbox__inner {
  background-color: #1890ff;
  border-color: #1890ff;
}

// 弹框样式
::v-deep .editor-dialog {
  .el-dialog__header {
    padding: 16px 20px;
    border-bottom: 1px solid #e8e8e8;
    
    .el-dialog__title {
      font-size: 16px;
      font-weight: 600;
      color: #333;
    }
  }

  .el-dialog__body {
    padding: 20px;
    
    .dialog-content {
      min-height: 350px;
      
      // Quill 编辑器样式调整
      .ql-container {
        min-height: 280px;
        font-size: 14px;
      }
      
      .ql-toolbar {
        border-radius: 4px 4px 0 0;
        background: #fafafa;
      }
      
      .ql-container {
        border-radius: 0 0 4px 4px;
      }
    }
  }

  .el-dialog__footer {
    padding: 12px 20px;
    border-top: 1px solid #e8e8e8;
    
    .dialog-footer {
      text-align: right;
    }
  }
}
</style>
